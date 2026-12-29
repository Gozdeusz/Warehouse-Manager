package pl.warehousemanager.repository;

import pl.warehousemanager.model.Supplier;
import pl.warehousemanager.model.SupplierData;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Optional;

/** JDBC access to suppliers. */
public class SupplierRepository {

    private static final String SELECT_SUPPLIER = "SELECT id, name, phone, email, address, active FROM suppliers";

    /** All suppliers, inactive ones too, by name. */
    public List<Supplier> findAll(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(SELECT_SUPPLIER + " ORDER BY name")) {
            return Jdbc.list(statement, SupplierRepository::map);
        }
    }

    /** Suppliers who delivered at least once, inactive ones too, to filter the delivery list by. */
    public List<Supplier> findWithDeliveries(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(SELECT_SUPPLIER
                + " WHERE EXISTS (SELECT 1 FROM deliveries d WHERE d.supplier_id = suppliers.id) ORDER BY name")) {
            return Jdbc.list(statement, SupplierRepository::map);
        }
    }

    /** The supplier with the id, if it exists. */
    public Optional<Supplier> findById(Connection connection, long id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(SELECT_SUPPLIER + " WHERE id = ?")) {
            statement.setLong(1, id);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(map(row)) : Optional.empty();
            }
        }
    }

    /** Checks whether a supplier other than {@code excludedId} already uses the name. */
    public boolean existsByName(Connection connection, String name, long excludedId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM suppliers WHERE name = ? AND id <> ?")) {
            statement.setString(1, name);
            statement.setLong(2, excludedId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next();
            }
        }
    }

    /** Adds an active supplier and returns its id. */
    public long insert(Connection connection, SupplierData data) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO suppliers (name, phone, email, address) VALUES (?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            setFields(statement, data);
            statement.executeUpdate();
            return Jdbc.generatedId(statement);
        }
    }

    /** Saves the supplier's details. */
    public void update(Connection connection, long id, SupplierData data) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE suppliers SET name = ?, phone = ?, email = ?, address = ? WHERE id = ?")) {
            setFields(statement, data);
            statement.setLong(5, id);
            statement.executeUpdate();
        }
    }

    /** Activates or deactivates the supplier. */
    public void updateActive(Connection connection, long id, boolean active) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE suppliers SET active = ? WHERE id = ?")) {
            statement.setBoolean(1, active);
            statement.setLong(2, id);
            statement.executeUpdate();
        }
    }

    private static void setFields(PreparedStatement statement, SupplierData data) throws SQLException {
        statement.setString(1, data.name());
        statement.setString(2, data.phone());
        statement.setString(3, data.email());
        statement.setString(4, data.address());
    }

    private static Supplier map(ResultSet row) throws SQLException {
        return new Supplier(
                row.getLong("id"),
                row.getString("name"),
                row.getString("phone"),
                row.getString("email"),
                row.getString("address"),
                row.getBoolean("active"));
    }
}
