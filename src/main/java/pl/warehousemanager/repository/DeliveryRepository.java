package pl.warehousemanager.repository;

import pl.warehousemanager.model.DeliveryLine;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.UUID;

public class DeliveryRepository {

    /** Inserts the header with a temporary unique number: the final number is built from the generated id. */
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

    public void updateNumber(Connection connection, long id, String number) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE deliveries SET delivery_number = ? WHERE id = ?")) {
            statement.setString(1, number);
            statement.setLong(2, id);
            statement.executeUpdate();
        }
    }

    public void insertItem(Connection connection, long deliveryId, DeliveryLine line) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO delivery_items (delivery_id, product_id, quantity, unit_purchase_price) VALUES (?, ?, ?, ?)")) {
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
}
