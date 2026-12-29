package pl.warehousemanager.repository;

import pl.warehousemanager.model.DailyOrders;
import pl.warehousemanager.model.DailyRevenue;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

/** Counts and daily sums for the main panel and the statistics. "Today" is the database's date. */
public class StatisticsRepository {

    /** Number of active products. */
    public int countActiveProducts(Connection connection) throws SQLException {
        return count(connection, "SELECT COUNT(*) FROM products WHERE active = TRUE");
    }

    /** Active products whose physical stock is below their minimum. */
    public int countBelowMinStock(Connection connection) throws SQLException {
        return count(connection, "SELECT COUNT(*) FROM products WHERE active = TRUE AND physical_stock < min_stock");
    }

    /** Number of orders awaiting payment. */
    public int countAwaitingPayment(Connection connection) throws SQLException {
        return count(connection, "SELECT COUNT(*) FROM orders WHERE status = 'NEW'");
    }

    /** Value of the orders completed today. */
    public BigDecimal revenueToday(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT COALESCE(SUM(total_amount), 0) FROM orders
                WHERE status = 'COMPLETED'
                  AND completed_at >= CURRENT_DATE AND completed_at < CURRENT_DATE + INTERVAL 1 DAY""");
             ResultSet row = statement.executeQuery()) {
            row.next();
            return row.getBigDecimal(1);
        }
    }

    /** Orders created between the dates (both inclusive), whatever their status. Days without orders are left out. */
    public List<DailyOrders> ordersPerDay(Connection connection, LocalDate from, LocalDate to) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT DATE(created_at) AS day,
                       SUM(delivery_type = 'PICKUP') AS pickup,
                       SUM(delivery_type = 'SHIPPING') AS shipping
                FROM orders
                WHERE created_at >= ? AND created_at < ?
                GROUP BY DATE(created_at)
                ORDER BY day""")) {
            statement.setObject(1, from.atStartOfDay());
            statement.setObject(2, to.plusDays(1).atStartOfDay());
            return Jdbc.list(statement, row -> new DailyOrders(row.getObject("day", LocalDate.class),
                    row.getInt("pickup"), row.getInt("shipping")));
        }
    }

    /**
     * Value of the COMPLETED orders by completion date, between the dates (both inclusive).
     * Days without revenue are left out.
     */
    public List<DailyRevenue> revenuePerDay(Connection connection, LocalDate from, LocalDate to) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT DATE(completed_at) AS day, SUM(total_amount) AS amount
                FROM orders
                WHERE status = 'COMPLETED' AND completed_at >= ? AND completed_at < ?
                GROUP BY DATE(completed_at)
                ORDER BY day""")) {
            statement.setObject(1, from.atStartOfDay());
            statement.setObject(2, to.plusDays(1).atStartOfDay());
            return Jdbc.list(statement,
                    row -> new DailyRevenue(row.getObject("day", LocalDate.class), row.getBigDecimal("amount")));
        }
    }

    private static int count(Connection connection, String sql) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet row = statement.executeQuery()) {
            row.next();
            return row.getInt(1);
        }
    }
}
