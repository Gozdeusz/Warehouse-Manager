package pl.warehousemanager.config;

import org.flywaydb.core.Flyway;

import javax.sql.DataSource;

/** Brings the database schema up to date with the Flyway migrations from {@code db/migration}. */
public final class DatabaseMigration {

    private DatabaseMigration() {
    }

    /** Applies the migrations the database does not have yet. */
    public static void migrate(DataSource dataSource) {
        Flyway.configure()
                .dataSource(dataSource)
                .load()
                .migrate();
    }
}
