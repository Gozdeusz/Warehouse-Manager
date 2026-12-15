package pl.warehousemanager.config;

import org.junit.jupiter.api.Test;
import pl.warehousemanager.testsupport.TestDatabase;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AppContextIT {

    /** The database is prepared in the background (E-43); closing the login window must not break a migration off. */
    @Test
    void closingRightAfterStartLeavesPreparedDatabase() throws IOException, SQLException {
        try (TestDatabase database = TestDatabase.open()) {
            database.clean();

            AppContext.start(TestDatabase.config()).close();

            assertEquals(0, database.migrate());
            assertEquals(1, mainAdministrators(database));
        }
    }

    private static long mainAdministrators(TestDatabase database) throws SQLException {
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT COUNT(*) FROM users WHERE username = 'admin' AND role = 'ADMIN' AND active = TRUE");
             ResultSet row = statement.executeQuery()) {
            row.next();
            return row.getLong(1);
        }
    }
}
