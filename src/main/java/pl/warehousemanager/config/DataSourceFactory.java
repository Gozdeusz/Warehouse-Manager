package pl.warehousemanager.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

public final class DataSourceFactory {

    private DataSourceFactory() {
    }

    public static HikariDataSource create(AppConfig config) {
        HikariConfig hikari = new HikariConfig();
        hikari.setPoolName("warehouse-pool");
        hikari.setJdbcUrl(config.dbUrl());
        hikari.setUsername(config.dbUser());
        hikari.setPassword(config.dbPassword());
        // Each query sees data committed by others, e.g. reservations read right after the products are locked.
        hikari.setTransactionIsolation("TRANSACTION_READ_COMMITTED");
        return new HikariDataSource(hikari);
    }
}
