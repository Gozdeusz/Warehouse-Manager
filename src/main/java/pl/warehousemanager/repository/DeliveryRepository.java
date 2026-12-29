package pl.warehousemanager.repository;

import pl.warehousemanager.model.Delivery;
import pl.warehousemanager.model.DeliveryFilter;
import pl.warehousemanager.model.DeliveryItem;
import pl.warehousemanager.model.DeliveryLine;
import pl.warehousemanager.model.DeliveryStatus;
import pl.warehousemanager.model.Supplier;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** JDBC access to deliveries and their items. */
public class DeliveryRepository {

    /**
     * The value adds up the items with a purchase price, the received quantities once received; it stays NULL when
     * none has a price.
     */
    private static final String SELECT_DELIVERY = """
            SELECT d.id, d.delivery_number, d.status, d.created_at, d.received_at, d.supplier_id,
                   s.name, s.phone, s.email, s.address, s.active,
                   u.full_name AS ordered_by, r.full_name AS received_by,
                   (SELECT COUNT(*) FROM delivery_items di WHERE di.delivery_id = d.id) AS item_count,
                   (SELECT SUM(COALESCE(di.received_quantity, di.ordered_quantity) * di.unit_purchase_price)
                    FROM delivery_items di WHERE di.delivery_id = d.id) AS total_value
            FROM deliveries d
            JOIN suppliers s ON s.id = d.supplier_id
            JOIN users u ON u.id = d.created_by
            LEFT JOIN users r ON r.id = d.received_by
            """;
    /** The date a delivery is filtered and sorted by: of its receipt, or of the order while it waits. */
    private static final String DELIVERY_DATE = "COALESCE(d.received_at, d.created_at)";

    /** A delivery locked for its receipt. */
    public record LockedDelivery(String number, DeliveryStatus status) {
    }

    /**
     * Inserts the header of an order to the supplier, waiting for receipt, with a temporary unique number: the final
     * number is built from the generated id.
     */
    public long insert(Connection connection, long supplierId, long createdBy) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO deliveries (delivery_number, supplier_id, created_by) VALUES (?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, UUID.randomUUID().toString());
            statement.setLong(2, supplierId);
            statement.setLong(3, createdBy);
            statement.executeUpdate();
            return Jdbc.generatedId(statement);
        }
    }

    /** Sets the delivery number, which is built from its id. */
    public void updateNumber(Connection connection, long id, String number) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE deliveries SET delivery_number = ? WHERE id = ?")) {
            statement.setString(1, number);
            statement.setLong(2, id);
            statement.executeUpdate();
        }
    }

    /** Adds an ordered item; its received quantity stays empty until the receipt. */
    public void insertItem(Connection connection, long deliveryId, DeliveryLine line) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO delivery_items (delivery_id, product_id, ordered_quantity, unit_purchase_price) "
                        + "VALUES (?, ?, ?, ?)")) {
            statement.setLong(1, deliveryId);
            statement.setLong(2, line.productId());
            statement.setInt(3, line.quantity());
            if (line.unitPurchasePrice() == null) {
                statement.setNull(4, Types.DECIMAL);
            } else {
                statement.setBigDecimal(4, line.unitPurchasePrice());
            }
            statement.executeUpdate();
        }
    }

    /** Locks the delivery row until the end of the transaction; empty when there is no such delivery. */
    public Optional<LockedDelivery> lock(Connection connection, long id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT delivery_number, status FROM deliveries WHERE id = ? FOR UPDATE")) {
            statement.setLong(1, id);
            try (ResultSet row = statement.executeQuery()) {
                return row.next()
                        ? Optional.of(new LockedDelivery(row.getString("delivery_number"),
                                DeliveryStatus.valueOf(row.getString("status"))))
                        : Optional.empty();
            }
        }
    }

    /** Saves the received quantity of one item. */
    public void receiveItem(Connection connection, long deliveryId, long productId, int quantity) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE delivery_items SET received_quantity = ? WHERE delivery_id = ? AND product_id = ?")) {
            statement.setInt(1, quantity);
            statement.setLong(2, deliveryId);
            statement.setLong(3, productId);
            statement.executeUpdate();
        }
    }

    /** Marks a delivery waiting for receipt as received; false when it was not waiting. */
    public boolean markReceived(Connection connection, long id, long receivedBy) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE deliveries SET status = 'RECEIVED', received_by = ?, received_at = NOW() "
                        + "WHERE id = ? AND status = 'ORDERED'")) {
            statement.setLong(1, receivedBy);
            statement.setLong(2, id);
            return statement.executeUpdate() == 1;
        }
    }

    /** Deliveries matching the filter: those waiting for receipt first, then the received ones, newest first. */
    public List<Delivery> find(Connection connection, DeliveryFilter filter) throws SQLException {
        List<String> conditions = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        if (filter.supplierId() != null) {
            conditions.add("d.supplier_id = ?");
            params.add(filter.supplierId());
        }
        if (filter.from() != null) {
            conditions.add(DELIVERY_DATE + " >= ?");
            params.add(filter.from().atStartOfDay());
        }
        if (filter.to() != null) {
            conditions.add(DELIVERY_DATE + " < ?");
            params.add(filter.to().plusDays(1).atStartOfDay());
        }
        String where = conditions.isEmpty() ? "" : "WHERE " + String.join(" AND ", conditions) + "\n";
        try (PreparedStatement statement = connection.prepareStatement(
                SELECT_DELIVERY + where + "ORDER BY d.status = 'ORDERED' DESC, " + DELIVERY_DATE
                        + " DESC, d.id DESC")) {
            Jdbc.bind(statement, params);
            return Jdbc.list(statement, DeliveryRepository::map);
        }
    }

    /** Items of the delivery with their products' SKU and name, by product id. */
    public List<DeliveryItem> findItems(Connection connection, long deliveryId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT di.product_id, p.sku, p.name, di.ordered_quantity, di.received_quantity, di.unit_purchase_price
                FROM delivery_items di
                JOIN products p ON p.id = di.product_id
                WHERE di.delivery_id = ?
                ORDER BY di.product_id""")) {
            statement.setLong(1, deliveryId);
            return Jdbc.list(statement, row -> new DeliveryItem(row.getLong("product_id"), row.getString("sku"),
                    row.getString("name"), row.getInt("ordered_quantity"),
                    row.getObject("received_quantity", Integer.class), row.getBigDecimal("unit_purchase_price")));
        }
    }

    private static Delivery map(ResultSet row) throws SQLException {
        Supplier supplier = new Supplier(row.getLong("supplier_id"), row.getString("name"), row.getString("phone"),
                row.getString("email"), row.getString("address"), row.getBoolean("active"));
        return new Delivery(row.getLong("id"), row.getString("delivery_number"),
                DeliveryStatus.valueOf(row.getString("status")), supplier,
                row.getObject("created_at", LocalDateTime.class), row.getString("ordered_by"),
                row.getObject("received_at", LocalDateTime.class), row.getString("received_by"),
                row.getInt("item_count"), row.getBigDecimal("total_value"));
    }
}
