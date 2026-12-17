package ru.itmo.routes.persistence;

import com.zaxxer.hikari.HikariDataSource;
import jakarta.transaction.RollbackException;
import jakarta.transaction.Status;
import jakarta.transaction.SystemException;
import jakarta.transaction.Transaction;
import jakarta.transaction.TransactionManager;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.hibernate.engine.jdbc.connections.spi.ConnectionProvider;
import org.hibernate.engine.transaction.jta.platform.spi.JtaPlatform;
import org.hibernate.service.spi.ServiceRegistryAwareService;
import org.hibernate.service.spi.ServiceRegistryImplementor;
import org.hibernate.service.spi.Stoppable;

public class JtaHikariConnectionProvider implements ConnectionProvider, ServiceRegistryAwareService, Stoppable {
    private final Supplier<DataSource> pool;
    private final Map<Transaction, TransactionBoundConnection> bindings = new ConcurrentHashMap<>();
    private final Set<Connection> bound = ConcurrentHashMap.newKeySet();
    private Supplier<TransactionManager> transactions = () -> null;

    public JtaHikariConnectionProvider() {
        this(DatabasePool::dataSource);
    }

    JtaHikariConnectionProvider(Supplier<DataSource> pool) {
        this.pool = pool;
    }

    @Override
    public void injectServices(ServiceRegistryImplementor registry) {
        JtaPlatform platform = registry.getService(JtaPlatform.class);
        if (platform != null) transactions = platform::retrieveTransactionManager;
    }

    void useTransactionManager(TransactionManager manager) {
        transactions = () -> manager;
    }

    @Override
    public Connection getConnection() throws SQLException {
        Transaction transaction = currentTransaction();
        if (transaction == null) return pool.get().getConnection();
        TransactionBoundConnection existing = bindings.get(transaction);
        if (existing != null && !existing.isReleased()) return existing.connection();
        return enlist(transaction);
    }

    @Override
    public void closeConnection(Connection connection) throws SQLException {
        if (!bound.contains(connection)) connection.close();
    }

    @Override public boolean supportsAggressiveRelease() { return true; }

    @Override
    public boolean isUnwrappableAs(Class<?> type) {
        return type.isInstance(this) || type.isAssignableFrom(HikariDataSource.class);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T unwrap(Class<T> type) {
        if (type.isInstance(this)) return (T) this;
        if (type.isAssignableFrom(HikariDataSource.class)) return (T) pool.get();
        throw new IllegalArgumentException("Нельзя привести провайдер соединений к " + type.getName());
    }

    @Override
    public void stop() {
        bindings.values().forEach(TransactionBoundConnection::release);
        DatabasePool.close();
    }

    int boundConnections() { return bound.size(); }

    private Connection enlist(Transaction transaction) throws SQLException {
        Connection connection = pool.get().getConnection();
        TransactionBoundConnection resource = new TransactionBoundConnection(connection, released -> {
            bindings.remove(transaction, released);
            bound.remove(released.connection());
        });
        try {
            connection.setAutoCommit(false);
            bound.add(connection);
            bindings.put(transaction, resource);
            if (!transaction.enlistResource(resource)) throw new SQLException("Транзакция отклонила соединение с БД");
            return connection;
        } catch (RollbackException | SystemException | SQLException | RuntimeException exception) {
            resource.release();
            if (exception instanceof SQLException sql) throw sql;
            throw new SQLException("Не удалось подключить соединение к JTA-транзакции", exception);
        }
    }

    private Transaction currentTransaction() throws SQLException {
        TransactionManager manager = transactions.get();
        if (manager == null) return null;
        try {
            Transaction transaction = manager.getTransaction();
            if (transaction == null) return null;
            int status = transaction.getStatus();
            if (status == Status.STATUS_NO_TRANSACTION) return null;
            if (status == Status.STATUS_ACTIVE || bindings.containsKey(transaction)) return transaction;
            throw new SQLException("Транзакция уже завершается или помечена для отката");
        } catch (SystemException exception) {
            throw new SQLException("Не удалось определить текущую транзакцию", exception);
        }
    }
}
