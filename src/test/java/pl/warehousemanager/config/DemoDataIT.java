package pl.warehousemanager.config;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import pl.warehousemanager.repository.TransactionRunner;
import pl.warehousemanager.repository.UserRepository;
import pl.warehousemanager.testsupport.TestDatabase;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The demo data: half a year of a small shop ending at the moment of loading. Whatever
 * day it is loaded on, it must look as if it was entered with the application.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DemoDataIT {

    private TestDatabase database;

    @BeforeAll
    void loadDemoData() throws IOException, SQLException {
        database = TestDatabase.open();
        database.recreateSchema();
        TransactionRunner transactions = new TransactionRunner(database.dataSource());
        assertTrue(new InitialDataLoader(transactions, new UserRepository())
                .loadIfEmpty(TestDatabase.ADMIN_PASSWORD, true));
    }

    @AfterAll
    void closeDatabase() {
        database.close();
    }

    @Test
    void hasSizeOfSmallShop() throws SQLException {
        assertEquals(3, count("SELECT COUNT(*) FROM users"));
        assertEquals(7, count("SELECT COUNT(*) FROM suppliers"));
        assertEquals(200, count("SELECT COUNT(*) FROM products"));
        assertEquals(80, count("""
                SELECT COUNT(*) FROM products p
                JOIN categories c ON c.id = p.category_id
                WHERE c.name IN ('Lodówki', 'Pralki i suszarki', 'Zmywarki', 'Kuchnie i piekarniki', 'Telewizory')"""));
        long orders = count("SELECT COUNT(*) FROM orders");
        assertTrue(orders > 2000 && orders < 3000, orders + " orders");
    }

    @Test
    void coversLastHalfYearAndNothingLater() throws SQLException {
        assertEquals(1, count("""
                SELECT MIN(created_at) < NOW() - INTERVAL 25 WEEK AND MAX(created_at) > NOW() - INTERVAL 3 DAY
                FROM orders"""));
        assertEquals(0, count("""
                SELECT COUNT(*) FROM orders
                WHERE created_at > NOW() OR paid_at > NOW() OR completed_at > NOW()"""));
        assertEquals(0, count("SELECT COUNT(*) FROM deliveries WHERE created_at > NOW() OR received_at > NOW()"));
        assertEquals(0, count("SELECT COUNT(*) FROM stock_movements WHERE created_at > NOW()"));
    }

    @Test
    void servesFiveToFortyCustomersDailyExceptSundays() throws SQLException {
        assertEquals(0, count("SELECT COUNT(*) FROM orders WHERE DAYOFWEEK(created_at) = 1"));
        assertEquals(0, count("""
                SELECT COUNT(*) FROM (SELECT COUNT(*) AS customers FROM orders
                                      WHERE created_at < CURRENT_DATE GROUP BY DATE(created_at)) AS days
                WHERE customers NOT BETWEEN 5 AND 40"""));
    }

    @Test
    void mostCustomersBuyOnceAndFewAreRegulars() throws SQLException {
        String purchases = "(SELECT COUNT(*) AS orders FROM orders GROUP BY customer_phone) AS customers";
        long customers = count("SELECT COUNT(*) FROM " + purchases);
        assertTrue(count("SELECT COUNT(*) FROM " + purchases + " WHERE orders = 1") > customers * 3 / 4);
        long regulars = count("SELECT COUNT(*) FROM " + purchases + " WHERE orders >= 5");
        assertTrue(regulars >= 5 && regulars <= 12, regulars + " regular customers");
    }

    @Test
    void ordersHaveSensibleSizeAndTotalsOfTheirItems() throws SQLException {
        assertEquals(1, count("SELECT MAX(total_amount) < 15000 FROM orders"));
        assertEquals(1, count("""
                SELECT MAX(oi.quantity) = 1 FROM order_items oi
                JOIN products p ON p.id = oi.product_id
                WHERE p.sku REGEXP '^(LO|PR|ZM|KU|TV)-'"""));
        assertEquals(0, count("""
                SELECT COUNT(*) FROM orders o
                WHERE NOT EXISTS (SELECT 1 FROM order_items oi WHERE oi.order_id = o.id)
                   OR o.total_amount <> (SELECT SUM(oi.quantity * oi.unit_price)
                                         FROM order_items oi WHERE oi.order_id = o.id)"""));
    }

    @Test
    void statusesAgreeWithDates() throws SQLException {
        assertEquals(0, count("""
                SELECT COUNT(*) FROM orders
                WHERE reserved_until <> created_at + INTERVAL 24 HOUR
                   OR paid_at NOT BETWEEN created_at AND reserved_until
                   OR completed_at < paid_at
                   OR status IN ('PAID', 'SHIPPED', 'COMPLETED') AND paid_at IS NULL
                   OR status IN ('NEW', 'EXPIRED') AND paid_at IS NOT NULL
                   OR (status = 'COMPLETED') <> (completed_at IS NOT NULL)
                   OR status = 'SHIPPED' AND delivery_type <> 'SHIPPING'
                   OR status = 'EXPIRED' AND reserved_until > NOW()"""));
        assertEquals(5, count("SELECT COUNT(DISTINCT status) FROM orders WHERE status <> 'NEW'"));
        // Most orders were completed, about every tenth was cancelled or expired.
        assertEquals(1, count("SELECT AVG(status IN ('CANCELLED', 'EXPIRED')) BETWEEN 0.05 AND 0.15 FROM orders"));
        assertTrue(count("SELECT COUNT(*) FROM deliveries WHERE status = 'ORDERED'") > 0);
    }

    @Test
    void stockOfEveryProductIsSumOfItsMovementsAndNeverWasNegative() throws SQLException {
        assertEquals(0, count("""
                SELECT COUNT(*) FROM products p
                WHERE p.physical_stock <> (SELECT COALESCE(SUM(m.quantity_delta), 0)
                                           FROM stock_movements m WHERE m.product_id = p.id)"""));
        assertEquals(0, count("""
                SELECT COUNT(*) FROM (SELECT SUM(quantity_delta) OVER (PARTITION BY product_id
                                          ORDER BY created_at, quantity_delta DESC, id) AS stock
                                      FROM stock_movements) AS history
                WHERE stock < 0"""));
    }

    @Test
    void reservedUnitsAreInStock() throws SQLException {
        assertEquals(0, count("""
                SELECT COUNT(*) FROM products p
                WHERE p.physical_stock < (SELECT COALESCE(SUM(oi.quantity), 0)
                                          FROM order_items oi
                                          JOIN orders o ON o.id = oi.order_id
                                          WHERE oi.product_id = p.id AND o.status = 'NEW')"""));
    }

    @Test
    void everyReceivedDeliveryItemHasMatchingMovement() throws SQLException {
        assertEquals(count("SELECT COUNT(*) FROM delivery_items WHERE received_quantity > 0"),
                count("SELECT COUNT(*) FROM stock_movements WHERE movement_type = 'DELIVERY'"));
        assertEquals(0, count("""
                SELECT COUNT(*) FROM delivery_items di
                JOIN deliveries d ON d.id = di.delivery_id
                WHERE (d.status = 'RECEIVED') <> (di.received_quantity IS NOT NULL)
                   OR d.received_at <= d.created_at
                   OR di.received_quantity > 0
                  AND NOT EXISTS (SELECT 1 FROM stock_movements m
                                  WHERE m.product_id = di.product_id
                                    AND m.movement_type = 'DELIVERY'
                                    AND m.quantity_delta = di.received_quantity
                                    AND m.reference_number = d.delivery_number
                                    AND m.created_by = d.received_by
                                    AND m.created_at = d.received_at)"""));
    }

    @Test
    void everyPaidOrderItemLeftStockAndCancelledOneCameBack() throws SQLException {
        assertEquals(count("""
                        SELECT COUNT(*) FROM order_items oi
                        JOIN orders o ON o.id = oi.order_id
                        WHERE o.paid_at IS NOT NULL"""),
                count("""
                        SELECT COUNT(*) FROM stock_movements m
                        JOIN orders o ON o.order_number = m.reference_number AND o.paid_at = m.created_at
                        JOIN order_items oi ON oi.order_id = o.id AND oi.product_id = m.product_id
                        WHERE m.movement_type = 'ORDER_OUT' AND m.quantity_delta = -oi.quantity"""));
        assertEquals(count("""
                        SELECT COUNT(*) FROM order_items oi
                        JOIN orders o ON o.id = oi.order_id
                        WHERE o.status = 'CANCELLED' AND o.paid_at IS NOT NULL"""),
                count("""
                        SELECT COUNT(*) FROM stock_movements m
                        JOIN orders o ON o.order_number = m.reference_number AND o.paid_at < m.created_at
                        JOIN order_items oi ON oi.order_id = o.id AND oi.product_id = m.product_id
                        WHERE m.movement_type = 'ORDER_CANCEL_IN' AND m.quantity_delta = oi.quantity"""));
    }

    @Test
    void documentNumbersFollowApplicationFormatWithoutGaps() throws SQLException {
        assertEquals(0, count(
                "SELECT COUNT(*) FROM deliveries WHERE delivery_number <> CONCAT('PZ/', LPAD(id, 6, '0'))"));
        assertEquals(0, count("SELECT COUNT(*) FROM orders WHERE order_number <> CONCAT('ZAM/', LPAD(id, 6, '0'))"));
        assertEquals(0, count("SELECT COUNT(*) - MAX(id) FROM deliveries"));
        assertEquals(0, count("SELECT COUNT(*) - MAX(id) FROM orders"));
    }

    private long count(String sql) throws SQLException {
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet row = statement.executeQuery()) {
            row.next();
            return row.getLong(1);
        }
    }
}
