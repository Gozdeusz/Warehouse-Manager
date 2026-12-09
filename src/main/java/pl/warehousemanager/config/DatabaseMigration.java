package pl.warehousemanager.config;

import org.flywaydb.core.Flyway;

import javax.sql.DataSource;

public final class DatabaseMigration {

    private DatabaseMigration() {
    }

    public static void migrate(DataSource dataSource) {
        Flyway.configure()
                .dataSource(dataSource)
                .load()
                .migrate();
    }
}
