package pl.warehousemanager.repository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pl.warehousemanager.exception.ConcurrentChangeException;
import pl.warehousemanager.exception.DataAccessException;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * Runs work in one JDBC transaction: commit on success, rollback on any error.
 * A lock conflict with another transaction becomes {@link ConcurrentChangeException} (a message for the user),
 * other SQL errors {@link DataAccessException}; business exceptions pass through unchanged.
 * There is no automatic retry: every operation can safely be repeated by the user.
 */
public final class TransactionRunner {

    private static final Logger log = LoggerFactory.getLogger(TransactionRunner.class);
    private static final int MYSQL_LOCK_WAIT_TIMEOUT = 1205;
    private static final int MYSQL_DEADLOCK = 1213;

    private final DataSource dataSource;

    /** Runner taking its connections from the pool. */
    public TransactionRunner(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /**
     * Runs the work in one transaction: commits it, or rolls it back after any exception. A deadlock or lock wait
     * timeout becomes a {@link pl.warehousemanager.exception.ConcurrentChangeException}, another database error a
     * {@link pl.warehousemanager.exception.DataAccessException}.
     */
    public <T> T inTransaction(SqlWork<T> work) {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                T result = work.execute(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                rollback(connection, e);
                throw e;
            }
        } catch (SQLException e) {
            if (e.getErrorCode() == MYSQL_DEADLOCK || e.getErrorCode() == MYSQL_LOCK_WAIT_TIMEOUT) {
                log.warn("Transaction rolled back after a lock conflict", e);
                throw new ConcurrentChangeException(e);
            }
            throw new DataAccessException("Database operation failed", e);
        }
    }

    private static void rollback(Connection connection, Exception cause) {
        try {
            connection.rollback();
        } catch (SQLException e) {
            cause.addSuppressed(e);
        }
    }
}
