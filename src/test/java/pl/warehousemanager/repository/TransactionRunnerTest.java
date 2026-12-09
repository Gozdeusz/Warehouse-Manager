package pl.warehousemanager.repository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import pl.warehousemanager.exception.ConcurrentChangeException;
import pl.warehousemanager.exception.DataAccessException;
import pl.warehousemanager.exception.ValidationException;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TransactionRunnerTest {

    private final Connection connection = mock(Connection.class);
    private TransactionRunner transactions;

    @BeforeEach
    void setUp() throws SQLException {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenReturn(connection);
        transactions = new TransactionRunner(dataSource);
    }

    @Test
    void commitsSuccessfulWork() throws SQLException {
        assertEquals("done", transactions.inTransaction(c -> "done"));

        InOrder order = inOrder(connection);
        order.verify(connection).setAutoCommit(false);
        order.verify(connection).commit();
        order.verify(connection).close();
        verify(connection, never()).rollback();
    }

    @Test
    void rollsBackAndWrapsSqlErrors() throws SQLException {
        SQLException failure = new SQLException("failure");

        DataAccessException error = assertThrows(DataAccessException.class,
                () -> transactions.inTransaction(c -> {
                    throw failure;
                }));

        assertSame(failure, error.getCause());
        verify(connection).rollback();
        verify(connection, never()).commit();
        verify(connection).close();
    }

    @ParameterizedTest
    @ValueSource(ints = {1213, 1205})
    void rollsBackAndReportsLockConflictToUser(int mysqlErrorCode) throws SQLException {
        SQLException conflict = new SQLException("lock conflict", "40001", mysqlErrorCode);

        ConcurrentChangeException error = assertThrows(ConcurrentChangeException.class,
                () -> transactions.inTransaction(c -> {
                    throw conflict;
                }));

        assertSame(conflict, error.getCause());
        assertTrue(error.getMessage().contains("Odśwież"), error.getMessage());
        verify(connection).rollback();
        verify(connection, never()).commit();
    }

    @Test
    void rollsBackAndPassesBusinessErrorsThrough() throws SQLException {
        ValidationException failure = new ValidationException("invalid");

        assertSame(failure, assertThrows(ValidationException.class,
                () -> transactions.inTransaction(c -> {
                    throw failure;
                })));

        verify(connection).rollback();
        verify(connection, never()).commit();
    }

    @Test
    void recognisesDuplicateKeyErrors() {
        assertTrue(new DataAccessException("failed", new SQLException("duplicate", "23000", 1062)).isDuplicateKey());
        assertFalse(new DataAccessException("failed", new SQLException("no parent", "23000", 1452)).isDuplicateKey());
    }
}
