package pl.warehousemanager.repository;

import pl.warehousemanager.model.Product;
import pl.warehousemanager.model.ProductData;
import pl.warehousemanager.model.ProductFilter;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** JDBC access to products and their physical stock. */
public class ProductRepository {

    /** Product row locked for an order: stock and catalog price at this moment. */
    public record LockedProduct(long id, String sku, String name, int physicalStock, BigDecimal salePrice,
                                boolean active) {
    }

    // reserved_quantity: units in unpaid orders whose 24 h reservation is still valid.
    private static final String SELECT_PRODUCT = """
            SELECT p.id, p.sku, p.name, p.category_id, c.name AS category_name,
                   p.manufacturer_id, m.name AS manufacturer_name, p.purchase_price, p.sale_price,
                   p.physical_stock, p.min_stock, p.active,
                   COALESCE((SELECT SUM(oi.quantity)
                             FROM order_items oi
                             JOIN orders o ON o.id = oi.order_id
                             WHERE oi.product_id = p.id
                               AND o.status = 'NEW'
                               AND o.reserved_until > NOW()), 0) AS reserved_quantity
            FROM products p
            JOIN categories c ON c.id = p.category_id
            JOIN manufacturers m ON m.id = p.manufacturer_id
            """;

    /** Products matching the filter. */
    public List<Product> search(Connection connection, ProductFilter filter) throws SQLException {
        List<String> conditions = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        if (filter.text() != null && !filter.text().isBlank()) {
            String pattern = Jdbc.containsPattern(filter.text().strip());
            conditions.add("(p.name LIKE ? OR p.sku LIKE ?)");
            params.add(pattern);
            params.add(pattern);
        }
        if (filter.categoryId() != null) {
            conditions.add("p.category_id = ?");
            params.add(filter.categoryId());
        }
        if (filter.manufacturerId() != null) {
            conditions.add("p.manufacturer_id = ?");
            params.add(filter.manufacturerId());
        }
        if (filter.belowMinStock()) {
            conditions.add("p.active = TRUE AND p.physical_stock < p.min_stock");
        }
        String where = conditions.isEmpty() ? "" : "WHERE " + String.join(" AND ", conditions) + "\n";
        try (PreparedStatement statement = connection.prepareStatement(SELECT_PRODUCT + where + "ORDER BY p.name")) {
            Jdbc.bind(statement, params);
            return Jdbc.list(statement, ProductRepository::map);
        }
    }

    /** The product with the id, if it exists. */
    public Optional<Product> findById(Connection connection, long id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(SELECT_PRODUCT + "WHERE p.id = ?")) {
            statement.setLong(1, id);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(map(row)) : Optional.empty();
            }
        }
    }

    /** Checks whether a product other than {@code excludedId} already uses the SKU. */
    public boolean existsBySku(Connection connection, String sku, long excludedId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM products WHERE sku = ? AND id <> ?")) {
            statement.setString(1, sku);
            statement.setLong(2, excludedId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next();
            }
        }
    }

    /** Adds an active product without stock and returns its id. */
    public long insert(Connection connection, ProductData data) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO products (sku, name, category_id, manufacturer_id, purchase_price, sale_price, min_stock) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            setFields(statement, data);
            statement.executeUpdate();
            return Jdbc.generatedId(statement);
        }
    }

    /** Saves the product's details; the stock does not change here. */
    public void update(Connection connection, long id, ProductData data) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE products SET sku = ?, name = ?, category_id = ?, manufacturer_id = ?, purchase_price = ?, "
                        + "sale_price = ?, min_stock = ? WHERE id = ?")) {
            setFields(statement, data);
            statement.setLong(8, id);
            statement.executeUpdate();
        }
    }

    /** Activates or deactivates the product. */
    public void updateActive(Connection connection, long id, boolean active) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE products SET active = ? WHERE id = ?")) {
            statement.setBoolean(1, active);
            statement.setLong(2, id);
            statement.executeUpdate();
        }
    }

    /** Locks the products in ascending id order for a stock change; returns the ids of the active ones. */
    public Set<Long> lockActiveIds(Connection connection, Collection<Long> ids) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, active FROM products WHERE id IN (" + Jdbc.placeholders(ids.size())
                        + ") ORDER BY id FOR UPDATE")) {
            Jdbc.bind(statement, List.copyOf(ids));
            try (ResultSet rows = statement.executeQuery()) {
                Set<Long> active = new HashSet<>();
                while (rows.next()) {
                    if (rows.getBoolean("active")) {
                        active.add(rows.getLong("id"));
                    }
                }
                return active;
            }
        }
    }

    /** Locks the products in ascending id order for an order; returns them with their current stock and price. */
    public List<LockedProduct> lockForOrder(Connection connection, Collection<Long> ids) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, sku, name, physical_stock, sale_price, active FROM products WHERE id IN ("
                        + Jdbc.placeholders(ids.size()) + ") ORDER BY id FOR UPDATE")) {
            Jdbc.bind(statement, List.copyOf(ids));
            return Jdbc.list(statement, row -> new LockedProduct(row.getLong("id"), row.getString("sku"),
                    row.getString("name"), row.getInt("physical_stock"), row.getBigDecimal("sale_price"),
                    row.getBoolean("active")));
        }
    }

    /** Takes units off the stock only if that many are left; returns false otherwise. */
    public boolean decreaseStock(Connection connection, long id, int quantity) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE products SET physical_stock = physical_stock - ? WHERE id = ? AND physical_stock >= ?")) {
            statement.setInt(1, quantity);
            statement.setLong(2, id);
            statement.setInt(3, quantity);
            return statement.executeUpdate() == 1;
        }
    }

    /** Adds units to the physical stock. */
    public void increaseStock(Connection connection, long id, int quantity) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE products SET physical_stock = physical_stock + ? WHERE id = ?")) {
            statement.setInt(1, quantity);
            statement.setLong(2, id);
            statement.executeUpdate();
        }
    }

    private static void setFields(PreparedStatement statement, ProductData data) throws SQLException {
        statement.setString(1, data.sku());
        statement.setString(2, data.name());
        statement.setLong(3, data.categoryId());
        statement.setLong(4, data.manufacturerId());
        statement.setBigDecimal(5, data.purchasePrice());
        statement.setBigDecimal(6, data.salePrice());
        statement.setInt(7, data.minStock());
    }

    private static Product map(ResultSet row) throws SQLException {
        return new Product(
                row.getLong("id"),
                row.getString("sku"),
                row.getString("name"),
                row.getLong("category_id"),
                row.getString("category_name"),
                row.getLong("manufacturer_id"),
                row.getString("manufacturer_name"),
                row.getBigDecimal("purchase_price"),
                row.getBigDecimal("sale_price"),
                row.getInt("physical_stock"),
                row.getInt("reserved_quantity"),
                row.getInt("min_stock"),
                row.getBoolean("active"));
    }
}
