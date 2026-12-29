package pl.warehousemanager.testsupport;

import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import pl.warehousemanager.config.AppConfig;
import pl.warehousemanager.config.DataSourceFactory;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** Test database from application-test.properties. Refuses any database whose name does not end with _test. */
public final class TestDatabase implements AutoCloseable {

    /** The small data set the integration tests are written for, see InitialDataLoader. */
    public static final String DATA_SCRIPT = "/db/seed/test_data.sql";

    /** Password of the main administrator in the test database. */
    public static final String ADMIN_PASSWORD = "admin-test-password";

    private static final Path CONFIG_FILE = Path.of("application-test.properties");

    private final HikariDataSource dataSource;
    private final Flyway flyway;

    private TestDatabase(HikariDataSource dataSource) {
        this.dataSource = dataSource;
        this.flyway = Flyway.configure()
                .dataSource(dataSource)
                .cleanDisabled(false)
                .load();
    }

    public static AppConfig config() throws IOException {
        if (!Files.exists(CONFIG_FILE)) {
            throw new IllegalStateException("Missing " + CONFIG_FILE.toAbsolutePath()
                    + " - copy application.example.properties and set the warehouse_manager_test database");
        }
        AppConfig config = AppConfig.load(CONFIG_FILE);
        return new AppConfig(config.dbUrl(), config.dbUser(), config.dbPassword(), config.demo(), ADMIN_PASSWORD);
    }

    public static TestDatabase open() throws IOException, SQLException {
        HikariDataSource dataSource = DataSourceFactory.create(config());
        try {
            String database = currentDatabase(dataSource);
            if (database == null || !database.endsWith("_test")) {
                throw new IllegalStateException(
                        "Refusing to use database '" + database + "': its name must end with _test");
            }
            return new TestDatabase(dataSource);
        } catch (SQLException | RuntimeException e) {
            dataSource.close();
            throw e;
        }
    }

    /** Drops every object. */
    public void clean() {
        flyway.clean();
    }

    /** Drops every object and migrates from scratch; returns the number of migrations run. */
    public int recreateSchema() {
        clean();
        return migrate();
    }

    public int migrate() {
        return flyway.migrate().migrationsExecuted;
    }

    public DataSource dataSource() {
        return dataSource;
    }

    public Connection connect() throws SQLException {
        return dataSource.getConnection();
    }

    @Override
    public void close() {
        dataSource.close();
    }

    private static String currentDatabase(DataSource dataSource) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT DATABASE()");
             ResultSet row = statement.executeQuery()) {
            row.next();
            return row.getString(1);
        }
    }
}
