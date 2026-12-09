package pl.warehousemanager.testsupport;

import pl.warehousemanager.repository.TransactionRunner;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public final class TestTransactions {

    private TestTransactions() {
    }

    /** Transactions over a mocked connection, for service unit tests with a mocked repository. */
    public static TransactionRunner withMockedConnection() throws SQLException {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenReturn(mock(Connection.class));
        return new TransactionRunner(dataSource);
    }
}
