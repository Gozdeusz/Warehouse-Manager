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
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The demo data described in doc/DEMO_DATA.md: small, consistent and covering the cases worth trying by hand. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DemoDataIT {

    private TestDatabase database;

    @BeforeAll
    void loadDemoData() throws IOException, SQLException {
        database = TestDatabase.open();
        database.recreateSchema();
        TransactionRunner transactions = new TransactionRunner(database.dataSource());
        assertTrue(new InitialDataLoader(transactions, new UserRepository()).loadIfEmpty(true));
    }

    @AfterAll
    void closeDatabase() {
        database.close();
    }

    @Test
    void hasAtMostTenRowsPerTableExceptMovements() throws SQLException {
        // Movements follow from the delivery and order documents (agreed limit: 20).
        Map<String, Long> expected = Map.of("users", 3L, "categories", 4L, "manufacturers", 4L, "suppliers", 3L,
                "products", 10L, "deliveries", 3L, "delivery_items", 10L, "orders", 8L, "order_items", 10L,
                "stock_movements", 18L);
        for (Map.Entry<String, Long> table : expected.entrySet()) {
            assertEquals(table.getValue(), count("SELECT COUNT(*) FROM " + table.getKey()), table.getKey());
        }
    }

    @Test
    void stockOfEveryProductIsSumOfItsMovements() throws SQLException {
        assertEquals(Map.of("TV-001", 7, "TV-002", 2, "TV-003", 14, "AU-001", 4, "AU-002", 8,
                "AU-003", 0, "MA-001", 10, "MA-002", 2, "MA-003", 2, "DA-001", 0), stockBySku());
        assertEquals(0, count("""
                SELECT COUNT(*) FROM products p
                WHERE p.physical_stock <> (SELECT COALESCE(SUM(m.quantity_delta), 0)
                                           FROM stock_movements m WHERE m.product_id = p.id)"""));
    }

    @Test
    void everyDeliveryItemHasMatchingMovement() throws SQLException {
        assertEquals(0, count("""
                SELECT COUNT(*) FROM delivery_items di
                JOIN deliveries d ON d.id = di.delivery_id
                WHERE NOT EXISTS (SELECT 1 FROM stock_movements m
                                  WHERE m.product_id = di.product_id
                                    AND m.movement_type = 'DELIVERY'
                                    AND m.quantity_delta = di.quantity
                                    AND m.reference_number = d.delivery_number
                                    AND m.created_by = d.created_by
                                    AND m.created_at = d.created_at)"""));
    }

    @Test
    void everyPaidOrderItemLeftStockAndCancelledOneCameBack() throws SQLException {
        assertEquals(0, count("""
                SELECT COUNT(*) FROM order_items oi
                JOIN orders o ON o.id = oi.order_id
                WHERE o.paid_at IS NOT NULL
                  AND NOT EXISTS (SELECT 1 FROM stock_movements m
                                  WHERE m.product_id = oi.product_id
                                    AND m.movement_type = 'ORDER_OUT'
                                    AND m.quantity_delta = -oi.quantity
                                    AND m.reference_number = o.order_number
                                    AND m.created_at = o.paid_at)"""));
        assertEquals(0, count("""
                SELECT COUNT(*) FROM order_items oi
                JOIN orders o ON o.id = oi.order_id
                WHERE o.status = 'CANCELLED' AND o.paid_at IS NOT NULL
                  AND NOT EXISTS (SELECT 1 FROM stock_movements m
                                  WHERE m.product_id = oi.product_id
                                    AND m.movement_type = 'ORDER_CANCEL_IN'
                                    AND m.quantity_delta = oi.quantity
                                    AND m.reference_number = o.order_number)"""));
    }

    @Test
    void documentNumbersFollowApplicationFormat() throws SQLException {
        assertEquals(0, count("SELECT COUNT(*) FROM deliveries WHERE delivery_number <> CONCAT('PZ/', LPAD(id, 6, '0'))"));
        assertEquals(0, count("SELECT COUNT(*) FROM orders WHERE order_number <> CONCAT('ZAM/', LPAD(id, 6, '0'))"));
    }

    @Test
    void orderTotalsAreSumsOfTheirItems() throws SQLException {
        assertEquals(0, count("""
                SELECT COUNT(*) FROM orders o
                WHERE o.total_amount <> (SELECT SUM(oi.quantity * oi.unit_price)
                                         FROM order_items oi WHERE oi.order_id = o.id)"""));
    }

    @Test
    void coversCasesWorthTestingByHand() throws SQLException {
        assertEquals(2, count("SELECT COUNT(*) FROM products WHERE active AND physical_stock < min_stock"));
        assertEquals(1, count("SELECT COUNT(*) FROM products WHERE active AND physical_stock = 0"));
        assertEquals(1, count("SELECT COUNT(*) FROM products WHERE NOT active"));
        assertEquals(1, count("SELECT COUNT(*) FROM categories WHERE NOT active"));
        assertEquals(1, count("SELECT COUNT(*) FROM manufacturers WHERE NOT active"));
        assertEquals(1, count("SELECT COUNT(*) FROM suppliers WHERE NOT active"));
        assertEquals(1, count("SELECT COUNT(*) FROM delivery_items WHERE unit_purchase_price IS NULL"));
        assertEquals(6, count("SELECT COUNT(DISTINCT status) FROM orders"));
        assertEquals(1, count("SELECT COUNT(*) FROM orders WHERE status = 'NEW' AND reserved_until > NOW()"));
        assertEquals(1, count("""
                SELECT COUNT(*) FROM order_items oi
                JOIN products p ON p.id = oi.product_id
                WHERE oi.unit_price <> p.sale_price"""));
    }

    private Map<String, Integer> stockBySku() throws SQLException {
        Map<String, Integer> stock = new HashMap<>();
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement("SELECT sku, physical_stock FROM products");
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                stock.put(rows.getString(1), rows.getInt(2));
            }
        }
        return stock;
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
