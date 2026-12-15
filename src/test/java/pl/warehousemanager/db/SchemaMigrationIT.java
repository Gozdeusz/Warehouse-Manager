package pl.warehousemanager.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import pl.warehousemanager.testsupport.TestDatabase;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SchemaMigrationIT {

    private static final String PASSWORD_HASH = "x".repeat(60);

    private static final int DUPLICATE_ENTRY = 1062;
    private static final int CHECK_VIOLATED = 3819;
    private static final int NO_PARENT_ROW = 1452;

    private TestDatabase database;

    @BeforeAll
    void migrateEmptyTestDatabase() throws IOException, SQLException {
        database = TestDatabase.open();
        assertEquals(2, database.recreateSchema()); // V1 schema, V2 orders to suppliers (E-40)
    }

    @AfterAll
    void closeDatabase() {
        database.close();
    }

    @Test
    void secondMigrationChangesNothing() {
        assertEquals(0, database.migrate());
    }

    @Test
    void createsTenApplicationTablesAndFlywayHistory() throws SQLException {
        Set<String> expected = Set.of("users", "categories", "manufacturers", "suppliers", "products",
                "deliveries", "delivery_items", "orders", "order_items", "stock_movements",
                "flyway_schema_history");
        Set<String> actual = new HashSet<>();
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE()");
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                actual.add(rows.getString(1));
            }
        }
        assertEquals(expected, actual);
    }

    @Test
    void rejectsInvalidData() throws SQLException {
        try (Connection connection = database.connect()) {
            connection.setAutoCommit(false);
            try {
                execute(connection, "INSERT INTO users (id, username, password_hash, full_name, role) "
                        + "VALUES (1, 'jan', ?, 'Jan Test', 'EMPLOYEE')", PASSWORD_HASH);
                execute(connection, "INSERT INTO categories (id, name) VALUES (1, 'Category')");
                execute(connection, "INSERT INTO manufacturers (id, name) VALUES (1, 'Manufacturer')");
                execute(connection, "INSERT INTO products "
                        + "(id, sku, name, category_id, manufacturer_id, purchase_price, sale_price) "
                        + "VALUES (1, 'SKU-1', 'Product', 1, 1, 10.00, 15.00)");
                execute(connection, "INSERT INTO orders (id, order_number, delivery_type, customer_name, "
                        + "customer_phone, total_amount, created_by, reserved_until) "
                        + "VALUES (1, 'ORD-1', 'PICKUP', 'Customer', '500100200', 15.00, 1, NOW())");
                execute(connection, "INSERT INTO suppliers (id, name) VALUES (1, 'Supplier')");
                execute(connection, "INSERT INTO deliveries (id, delivery_number, supplier_id, created_by) "
                        + "VALUES (1, 'PZ-1', 1, 1)");
                execute(connection, "INSERT INTO delivery_items (delivery_id, product_id, ordered_quantity) "
                        + "VALUES (1, 1, 5)");

                assertRejected(DUPLICATE_ENTRY, connection, "INSERT INTO products "
                        + "(sku, name, category_id, manufacturer_id, purchase_price, sale_price) "
                        + "VALUES ('SKU-1', 'Copy', 1, 1, 10.00, 15.00)");
                assertRejected(DUPLICATE_ENTRY, connection, "INSERT INTO users "
                        + "(username, password_hash, full_name, role) VALUES ('JAN', ?, 'Copy', 'EMPLOYEE')",
                        PASSWORD_HASH);
                assertRejected(CHECK_VIOLATED, connection,
                        "UPDATE products SET physical_stock = -1 WHERE id = 1");
                assertRejected(CHECK_VIOLATED, connection, "INSERT INTO order_items "
                        + "(order_id, product_id, quantity, unit_price) VALUES (1, 1, 0, 15.00)");
                assertRejected(CHECK_VIOLATED, connection,
                        "UPDATE orders SET status = 'UNKNOWN' WHERE id = 1");
                assertRejected(CHECK_VIOLATED, connection, "INSERT INTO orders (order_number, delivery_type, "
                        + "customer_name, customer_phone, total_amount, created_by, reserved_until) "
                        + "VALUES ('ORD-2', 'SHIPPING', 'Customer', '500100200', 15.00, 1, NOW())");
                assertRejected(NO_PARENT_ROW, connection, "INSERT INTO order_items "
                        + "(order_id, product_id, quantity, unit_price) VALUES (1, 999, 1, 15.00)");
                assertRejected(CHECK_VIOLATED, connection, "UPDATE deliveries SET status = 'UNKNOWN' WHERE id = 1");
                assertRejected(CHECK_VIOLATED, connection, "UPDATE deliveries SET status = 'RECEIVED' WHERE id = 1");
                assertRejected(CHECK_VIOLATED, connection,
                        "UPDATE delivery_items SET received_quantity = 6 WHERE delivery_id = 1");
                assertRejected(CHECK_VIOLATED, connection,
                        "UPDATE delivery_items SET received_quantity = -1 WHERE delivery_id = 1");
            } finally {
                connection.rollback();
            }
        }
    }

    private static void execute(Connection connection, String sql, Object... params) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                statement.setObject(i + 1, params[i]);
            }
            statement.executeUpdate();
        }
    }

    private static void assertRejected(int expectedErrorCode, Connection connection, String sql, Object... params) {
        SQLException error = assertThrows(SQLException.class, () -> execute(connection, sql, params), sql);
        assertEquals(expectedErrorCode, error.getErrorCode(), sql);
    }
}
