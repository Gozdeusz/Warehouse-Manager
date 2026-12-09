package pl.warehousemanager.repository;

import pl.warehousemanager.model.MovementFilter;
import pl.warehousemanager.model.MovementType;
import pl.warehousemanager.model.StockMovement;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class StockMovementRepository {

    private static final String SELECT_MOVEMENT = """
            SELECT m.id, m.created_at, p.sku, p.name AS product_name, m.movement_type,
                   m.quantity_delta, m.reference_number, u.full_name
            FROM stock_movements m
            JOIN products p ON p.id = m.product_id
            JOIN users u ON u.id = m.created_by
            """;

    public void insert(Connection connection, long productId, MovementType type, int quantityDelta,
                       String referenceNumber, long createdBy) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO stock_movements (product_id, movement_type, quantity_delta, reference_number, created_by) "
                        + "VALUES (?, ?, ?, ?, ?)")) {
            statement.setLong(1, productId);
            statement.setString(2, type.name());
            statement.setInt(3, quantityDelta);
            statement.setString(4, referenceNumber);
            statement.setLong(5, createdBy);
            statement.executeUpdate();
        }
    }

    public List<StockMovement> find(Connection connection, MovementFilter filter) throws SQLException {
        List<String> conditions = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        if (filter.productId() != null) {
            conditions.add("m.product_id = ?");
            params.add(filter.productId());
        }
        if (filter.type() != null) {
            conditions.add("m.movement_type = ?");
            params.add(filter.type().name());
        }
        if (filter.from() != null) {
            conditions.add("m.created_at >= ?");
            params.add(filter.from().atStartOfDay());
        }
        if (filter.to() != null) {
            conditions.add("m.created_at < ?");
            params.add(filter.to().plusDays(1).atStartOfDay());
        }
        String where = conditions.isEmpty() ? "" : "WHERE " + String.join(" AND ", conditions) + "\n";
        try (PreparedStatement statement = connection.prepareStatement(
                SELECT_MOVEMENT + where + "ORDER BY m.created_at DESC, m.id DESC")) {
            Jdbc.bind(statement, params);
            try (ResultSet rows = statement.executeQuery()) {
                List<StockMovement> movements = new ArrayList<>();
                while (rows.next()) {
                    movements.add(map(rows));
                }
                return movements;
            }
        }
    }

    private static StockMovement map(ResultSet row) throws SQLException {
        return new StockMovement(
                row.getLong("id"),
                row.getObject("created_at", LocalDateTime.class),
                row.getString("sku"),
                row.getString("product_name"),
                MovementType.valueOf(row.getString("movement_type")),
                row.getInt("quantity_delta"),
                row.getString("reference_number"),
                row.getString("full_name"));
    }
}
