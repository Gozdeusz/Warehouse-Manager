package pl.warehousemanager.repository;

import pl.warehousemanager.model.DictionaryItem;
import pl.warehousemanager.model.DictionaryType;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Optional;

/** Categories and manufacturers: two tables with the same columns. */
public class DictionaryRepository {

    /** All items of the dictionary, inactive ones too, by name. */
    public List<DictionaryItem> findAll(Connection connection, DictionaryType type) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, name, active FROM " + table(type) + " ORDER BY name")) {
            return Jdbc.list(statement, DictionaryRepository::map);
        }
    }

    /** The item with the id, if it exists. */
    public Optional<DictionaryItem> findById(Connection connection, DictionaryType type, long id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, name, active FROM " + table(type) + " WHERE id = ?")) {
            statement.setLong(1, id);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(map(row)) : Optional.empty();
            }
        }
    }

    /** Checks whether an entry other than {@code excludedId} already uses the name. */
    public boolean existsByName(Connection connection, DictionaryType type, String name, long excludedId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM " + table(type) + " WHERE name = ? AND id <> ?")) {
            statement.setString(1, name);
            statement.setLong(2, excludedId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next();
            }
        }
    }

    /** Adds an active item and returns its id. */
    public long insert(Connection connection, DictionaryType type, String name) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO " + table(type) + " (name) VALUES (?)", Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, name);
            statement.executeUpdate();
            return Jdbc.generatedId(statement);
        }
    }

    /** Renames the item. */
    public void updateName(Connection connection, DictionaryType type, long id, String name) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE " + table(type) + " SET name = ? WHERE id = ?")) {
            statement.setString(1, name);
            statement.setLong(2, id);
            statement.executeUpdate();
        }
    }

    /** Activates or deactivates the item. */
    public void updateActive(Connection connection, DictionaryType type, long id, boolean active) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE " + table(type) + " SET active = ? WHERE id = ?")) {
            statement.setBoolean(1, active);
            statement.setLong(2, id);
            statement.executeUpdate();
        }
    }

    // Table names come only from this switch, never from user input.
    private static String table(DictionaryType type) {
        return switch (type) {
            case CATEGORY -> "categories";
            case MANUFACTURER -> "manufacturers";
        };
    }

    private static DictionaryItem map(ResultSet row) throws SQLException {
        return new DictionaryItem(row.getLong("id"), row.getString("name"), row.getBoolean("active"));
    }
}
