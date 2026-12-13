package ru.itmo.routes.persistence;

import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.Transaction;
import jakarta.transaction.TransactionManager;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import javax.transaction.xa.XAException;
import javax.transaction.xa.XAResource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JtaHikariConnectionProviderTest {
    private final List<FakeConnection> opened = new ArrayList<>();
    private final FakeTransaction transaction = new FakeTransaction();
    private FakeTransaction current;
    private JtaHikariConnectionProvider provider;

    @BeforeEach
    void setUp() {
        DataSource pool = (DataSource) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{DataSource.class},
                (proxy, method, args) -> {
                    if (!method.getName().equals("getConnection")) throw new UnsupportedOperationException(method.getName());
                    FakeConnection connection = new FakeConnection();
                    opened.add(connection);
                    return connection.proxy;
                });
        provider = new JtaHikariConnectionProvider(() -> pool);
        provider.useTransactionManager((TransactionManager) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{TransactionManager.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getTransaction")) return current == null ? null : current.proxy;
                    throw new UnsupportedOperationException(method.getName());
                }));
    }

    @Test
    void returnsPlainPooledConnectionOutsideTransaction() throws Exception {
        Connection connection = provider.getConnection();
        provider.closeConnection(connection);
        assertThat(opened).hasSize(1);
        assertThat(opened.get(0).closed).isTrue();
        assertThat(opened.get(0).autoCommit).isTrue();
        assertThat(transaction.resources).isEmpty();
    }

    @Test
    void bindsOneConnectionPerTransactionAndCommitsThroughEnlistedResource() throws Exception {
        current = transaction;
        Connection first = provider.getConnection();
        provider.closeConnection(first);
        Connection second = provider.getConnection();
        assertThat(second).isSameAs(first);
        assertThat(opened).hasSize(1);
        assertThat(opened.get(0).autoCommit).isFalse();
        assertThat(opened.get(0).closed).isFalse();
        assertThat(transaction.resources).hasSize(1).first().isInstanceOf(org.jboss.tm.LastResource.class);

        transaction.resources.get(0).commit(null, true);
        assertThat(opened.get(0).commits).isEqualTo(1);
        assertThat(opened.get(0).closed).isTrue();
        assertThat(provider.boundConnections()).isZero();
    }

    @Test
    void rollsBackAndReleasesConnectionWhenTransactionIsRolledBack() throws Exception {
        current = transaction;
        provider.getConnection();
        transaction.resources.get(0).rollback(null);
        assertThat(opened.get(0).rollbacks).isEqualTo(1);
        assertThat(opened.get(0).commits).isZero();
        assertThat(opened.get(0).closed).isTrue();
        assertThat(provider.boundConnections()).isZero();
    }

    @Test
    void separateTransactionsGetSeparateConnections() throws Exception {
        current = transaction;
        Connection outer = provider.getConnection();
        current = new FakeTransaction();
        Connection inner = provider.getConnection();
        assertThat(inner).isNotSameAs(outer);
        assertThat(provider.boundConnections()).isEqualTo(2);
    }

    @Test
    void reportsFailedCommitAsRollbackToTransactionManager() throws Exception {
        current = transaction;
        provider.getConnection();
        opened.get(0).failCommit = true;
        assertThatThrownBy(() -> transaction.resources.get(0).commit(null, true))
                .isInstanceOfSatisfying(XAException.class, error -> assertThat(error.errorCode).isEqualTo(XAException.XA_RBROLLBACK));
        assertThat(opened.get(0).rollbacks).isEqualTo(1);
        assertThat(opened.get(0).closed).isTrue();
    }

    @Test
    void refusesNewConnectionForTransactionMarkedForRollback() {
        transaction.status = Status.STATUS_MARKED_ROLLBACK;
        current = transaction;
        assertThatThrownBy(provider::getConnection).isInstanceOf(java.sql.SQLException.class);
        assertThat(opened).isEmpty();
    }

    @Test
    void releasesConnectionWhenEnlistmentFails() {
        transaction.acceptResources = false;
        current = transaction;
        assertThatThrownBy(provider::getConnection).isInstanceOf(java.sql.SQLException.class);
        assertThat(opened.get(0).closed).isTrue();
        assertThat(provider.boundConnections()).isZero();
    }

    private static final class FakeConnection {
        boolean autoCommit = true;
        boolean closed;
        boolean failCommit;
        int commits;
        int rollbacks;
        final Connection proxy = (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Connection.class},
                (self, method, args) -> switch (method.getName()) {
                    case "setAutoCommit" -> { autoCommit = (Boolean) args[0]; yield null; }
                    case "getAutoCommit" -> autoCommit;
                    case "commit" -> {
                        if (failCommit) throw new java.sql.SQLException("serialization failure");
                        commits++;
                        yield null;
                    }
                    case "rollback" -> { rollbacks++; yield null; }
                    case "close" -> { closed = true; yield null; }
                    case "isClosed" -> closed;
                    case "hashCode" -> System.identityHashCode(self);
                    case "equals" -> self == args[0];
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static final class FakeTransaction {
        int status = Status.STATUS_ACTIVE;
        boolean acceptResources = true;
        final List<XAResource> resources = new ArrayList<>();
        final Transaction proxy = (Transaction) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Transaction.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getStatus" -> status;
                    case "enlistResource" -> {
                        if (acceptResources) resources.add((XAResource) args[0]);
                        yield acceptResources;
                    }
                    case "registerSynchronization" -> { ((Synchronization) args[0]).getClass(); yield null; }
                    case "hashCode" -> System.identityHashCode(self);
                    case "equals" -> self == args[0];
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }
}
