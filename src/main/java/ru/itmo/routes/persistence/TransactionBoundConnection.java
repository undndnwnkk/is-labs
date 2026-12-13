package ru.itmo.routes.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import javax.transaction.xa.XAException;
import javax.transaction.xa.XAResource;
import javax.transaction.xa.Xid;
import org.jboss.tm.LastResource;

final class TransactionBoundConnection implements XAResource, LastResource {
    private final Connection connection;
    private final Consumer<TransactionBoundConnection> onRelease;
    private final AtomicBoolean released = new AtomicBoolean();

    TransactionBoundConnection(Connection connection, Consumer<TransactionBoundConnection> onRelease) {
        this.connection = connection;
        this.onRelease = onRelease;
    }

    Connection connection() { return connection; }

    @Override
    public void commit(Xid xid, boolean onePhase) throws XAException {
        try {
            connection.commit();
        } catch (SQLException exception) {
            try {
                connection.rollback();
            } catch (SQLException rollback) {
                exception.addSuppressed(rollback);
            }
            throw failure(XAException.XA_RBROLLBACK, exception);
        } finally {
            release();
        }
    }

    @Override
    public void rollback(Xid xid) throws XAException {
        try {
            connection.rollback();
        } catch (SQLException exception) {
            throw failure(XAException.XAER_RMERR, exception);
        } finally {
            release();
        }
    }

    @Override public int prepare(Xid xid) { return XA_OK; }
    @Override public void start(Xid xid, int flags) {}
    @Override public void end(Xid xid, int flags) {}
    @Override public void forget(Xid xid) { release(); }
    @Override public Xid[] recover(int flag) { return new Xid[0]; }
    @Override public boolean isSameRM(XAResource other) { return other == this; }
    @Override public int getTransactionTimeout() { return 0; }
    @Override public boolean setTransactionTimeout(int seconds) { return false; }

    void release() {
        if (!released.compareAndSet(false, true)) return;
        try {
            connection.close();
        } catch (SQLException ignored) {
        } finally {
            onRelease.accept(this);
        }
    }

    boolean isReleased() { return released.get(); }

    private static XAException failure(int code, SQLException cause) {
        XAException exception = new XAException(code);
        exception.initCause(cause);
        return exception;
    }
}
