package pl.warehousemanager.repository;

import pl.warehousemanager.model.CustomerData;
import pl.warehousemanager.model.DeliveryType;
import pl.warehousemanager.model.NewOrder;
import pl.warehousemanager.model.Order;
import pl.warehousemanager.model.OrderItem;
import pl.warehousemanager.model.OrderStatus;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** JDBC access to customer orders and their items. */
public class OrderRepository {

    /** Order row locked for a change; the reservation is checked against the database clock. */
    public record LockedOrder(long id, String number, DeliveryType deliveryType, OrderStatus status,
                              boolean reservationValid, long createdBy) {
    }

    private static final String SELECT_ORDER = """
            SELECT o.id, o.order_number, o.delivery_type, o.status, o.customer_name, o.customer_phone,
                   o.shipping_address, o.total_amount, u.full_name, o.created_at, o.reserved_until,
                   o.paid_at, o.completed_at
            FROM orders o
            JOIN users u ON u.id = o.created_by
            """;

    /** Saves a new order reserved for 24 hours of database time, with a temporary unique number. */
    public long insert(Connection connection, NewOrder order, BigDecimal totalAmount, long createdBy)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO orders (order_number, delivery_type, customer_name, customer_phone, shipping_address, "
                        + "total_amount, created_by, reserved_until) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, NOW() + INTERVAL 24 HOUR)",
                Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, UUID.randomUUID().toString());
            statement.setString(2, order.deliveryType().name());
            statement.setString(3, order.customerName());
            statement.setString(4, order.customerPhone());
            statement.setString(5, order.shippingAddress());
            statement.setBigDecimal(6, totalAmount);
            statement.setLong(7, createdBy);
            statement.executeUpdate();
            return Jdbc.generatedId(statement);
        }
    }

    /** Sets the order number, which is built from its id. */
    public void updateNumber(Connection connection, long id, String number) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE orders SET order_number = ? WHERE id = ?")) {
            statement.setString(1, number);
            statement.setLong(2, id);
            statement.executeUpdate();
        }
    }

    /** Adds an item with its unit price. */
    public void insertItem(Connection connection, long orderId, OrderItem item) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO order_items (order_id, product_id, quantity, unit_price) VALUES (?, ?, ?, ?)")) {
            statement.setLong(1, orderId);
            statement.setLong(2, item.productId());
            statement.setInt(3, item.quantity());
            statement.setBigDecimal(4, item.unitPrice());
            statement.executeUpdate();
        }
    }

    /** Adds (or with a negative change takes) units on the order's line; returns false when there is no such line. */
    public boolean changeItemQuantity(Connection connection, long orderId, long productId, int change)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE order_items SET quantity = quantity + ? WHERE order_id = ? AND product_id = ?")) {
            statement.setInt(1, change);
            statement.setLong(2, orderId);
            statement.setLong(3, productId);
            return statement.executeUpdate() == 1;
        }
    }

    /** Returns false when the order had no line of the product. */
    public boolean deleteItem(Connection connection, long orderId, long productId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM order_items WHERE order_id = ? AND product_id = ?")) {
            statement.setLong(1, orderId);
            statement.setLong(2, productId);
            return statement.executeUpdate() == 1;
        }
    }

    /** Units of the product on the order's line, 0 when there is no such line. */
    public int itemQuantity(Connection connection, long orderId, long productId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT quantity FROM order_items WHERE order_id = ? AND product_id = ?")) {
            statement.setLong(1, orderId);
            statement.setLong(2, productId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? row.getInt(1) : 0;
            }
        }
    }

    /** Number of items of the order. */
    public int countItems(Connection connection, long orderId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT COUNT(*) FROM order_items WHERE order_id = ?")) {
            statement.setLong(1, orderId);
            try (ResultSet row = statement.executeQuery()) {
                row.next();
                return row.getInt(1);
            }
        }
    }

    /** Sets the order's total to the value of its lines at their saved prices. */
    public void updateTotal(Connection connection, long orderId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE orders SET total_amount = "
                        + "(SELECT SUM(quantity * unit_price) FROM order_items WHERE order_id = ?) WHERE id = ?")) {
            statement.setLong(1, orderId);
            statement.setLong(2, orderId);
            statement.executeUpdate();
        }
    }

    /** Saves the way of delivery and the customer's details. */
    public void updateCustomer(Connection connection, long orderId, CustomerData customer) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE orders SET delivery_type = ?, customer_name = ?, customer_phone = ?, shipping_address = ? "
                        + "WHERE id = ?")) {
            statement.setString(1, customer.deliveryType().name());
            statement.setString(2, customer.fullName());
            statement.setString(3, customer.phone());
            statement.setString(4, customer.shippingAddress());
            statement.setLong(5, orderId);
            statement.executeUpdate();
        }
    }

    /** The newest orders, at most {@code limit}; a null status means all orders. */
    public List<Order> find(Connection connection, OrderStatus status, int limit) throws SQLException {
        String where = status == null ? "" : "WHERE o.status = ?\n";
        try (PreparedStatement statement = connection.prepareStatement(
                SELECT_ORDER + where + "ORDER BY o.created_at DESC, o.id DESC LIMIT ?")) {
            Jdbc.bind(statement, status == null ? List.of(limit) : List.of(status.name(), limit));
            return Jdbc.list(statement, OrderRepository::map);
        }
    }

    /** The order with the id, if it exists. */
    public Optional<Order> findById(Connection connection, long id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(SELECT_ORDER + "WHERE o.id = ?")) {
            statement.setLong(1, id);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(map(row)) : Optional.empty();
            }
        }
    }

    /** Items in ascending product id order, the order in which products are locked. */
    public List<OrderItem> findItems(Connection connection, long orderId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT oi.product_id, p.sku, p.name, oi.quantity, oi.unit_price
                FROM order_items oi
                JOIN products p ON p.id = oi.product_id
                WHERE oi.order_id = ?
                ORDER BY oi.product_id""")) {
            statement.setLong(1, orderId);
            return Jdbc.list(statement, row -> new OrderItem(row.getLong("product_id"), row.getString("sku"),
                    row.getString("name"), row.getInt("quantity"), row.getBigDecimal("unit_price")));
        }
    }

    /** Locks the order row until the end of the transaction; the result also says whether its reservation is valid. */
    public Optional<LockedOrder> lockById(Connection connection, long id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, order_number, delivery_type, status, reserved_until > NOW() AS reservation_valid, "
                        + "created_by FROM orders WHERE id = ? FOR UPDATE")) {
            statement.setLong(1, id);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) {
                    return Optional.empty();
                }
                return Optional.of(new LockedOrder(row.getLong("id"), row.getString("order_number"),
                        DeliveryType.valueOf(row.getString("delivery_type")),
                        OrderStatus.valueOf(row.getString("status")), row.getBoolean("reservation_valid"),
                        row.getLong("created_by")));
            }
        }
    }

    /** Also records when the order was paid or completed. */
    public void updateStatus(Connection connection, long id, OrderStatus status) throws SQLException {
        String time = switch (status) {
            case PAID -> ", paid_at = NOW()";
            case COMPLETED -> ", completed_at = NOW()";
            default -> "";
        };
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE orders SET status = ?" + time + " WHERE id = ?")) {
            statement.setString(1, status.name());
            statement.setLong(2, id);
            statement.executeUpdate();
        }
    }

    /**
     * Ends unpaid reservations older than 24 hours; returns the number of expired orders.
     * Overdue orders are read without locks and changed one by one by id, so each order row is locked the same way
     * as in payment and cancellation. A single UPDATE through the status index deadlocked with them.
     */
    public int expireOverdue(Connection connection) throws SQLException {
        List<Long> overdue;
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id FROM orders WHERE status = 'NEW' AND reserved_until <= NOW() ORDER BY id")) {
            overdue = Jdbc.list(statement, row -> row.getLong("id"));
        }
        if (overdue.isEmpty()) {
            return 0;
        }
        int expired = 0;
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE orders SET status = 'EXPIRED' WHERE id = ? AND status = 'NEW' AND reserved_until <= NOW()")) {
            for (long id : overdue) {
                statement.setLong(1, id);
                expired += statement.executeUpdate();
            }
        }
        return expired;
    }

    /** Units of the given products held by valid reservations of unpaid orders. */
    public Map<Long, Integer> reservedQuantities(Connection connection, Collection<Long> productIds)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT oi.product_id, SUM(oi.quantity) AS reserved FROM order_items oi "
                        + "JOIN orders o ON o.id = oi.order_id "
                        + "WHERE oi.product_id IN (" + Jdbc.placeholders(productIds.size()) + ") "
                        + "AND o.status = 'NEW' AND o.reserved_until > NOW() GROUP BY oi.product_id")) {
            Jdbc.bind(statement, List.copyOf(productIds));
            try (ResultSet rows = statement.executeQuery()) {
                Map<Long, Integer> reserved = new HashMap<>();
                while (rows.next()) {
                    reserved.put(rows.getLong("product_id"), rows.getInt("reserved"));
                }
                return reserved;
            }
        }
    }

    private static Order map(ResultSet row) throws SQLException {
        return new Order(
                row.getLong("id"),
                row.getString("order_number"),
                DeliveryType.valueOf(row.getString("delivery_type")),
                OrderStatus.valueOf(row.getString("status")),
                row.getString("customer_name"),
                row.getString("customer_phone"),
                row.getString("shipping_address"),
                row.getBigDecimal("total_amount"),
                row.getString("full_name"),
                row.getObject("created_at", LocalDateTime.class),
                row.getObject("reserved_until", LocalDateTime.class),
                row.getObject("paid_at", LocalDateTime.class),
                row.getObject("completed_at", LocalDateTime.class));
    }
}
