package pl.warehousemanager.config;

import com.zaxxer.hikari.HikariDataSource;

/** Creates the HikariCP connection pool for the configured MySQL database. */
public final class DataSourceFactory {

    private DataSourceFactory() {
    }

    /** The pool connects with its first query, not here, so that the window does not wait for the database. */
    public static HikariDataSource create(AppConfig config) {
        HikariDataSource dataSource = new HikariDataSource();
        dataSource.setPoolName("warehouse-pool");
        dataSource.setJdbcUrl(config.dbUrl());
        dataSource.setUsername(config.dbUser());
        dataSource.setPassword(config.dbPassword());
        // Each query sees data committed by others, e.g. reservations read right after the products are locked.
        dataSource.setTransactionIsolation("TRANSACTION_READ_COMMITTED");
        return dataSource;
    }
}
