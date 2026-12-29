package pl.warehousemanager.repository;

import pl.warehousemanager.model.Role;
import pl.warehousemanager.model.User;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** JDBC access to user accounts. */
public class UserRepository {

    private static final String SELECT_USER =
            "SELECT id, username, full_name, role, active, created_at FROM users";

    /** An account with its password hash, read only to check a login. */
    public record Credentials(User user, String passwordHash) {
    }

    /** The account with the login and its password hash, if it exists. */
    public Optional<Credentials> findCredentials(Connection connection, String username) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, username, full_name, role, active, created_at, password_hash "
                        + "FROM users WHERE username = ?")) {
            statement.setString(1, username);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) {
                    return Optional.empty();
                }
                return Optional.of(new Credentials(map(row), row.getString("password_hash")));
            }
        }
    }

    /** All accounts, by login. */
    public List<User> findAll(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(SELECT_USER + " ORDER BY username")) {
            return Jdbc.list(statement, UserRepository::map);
        }
    }

    /** The account with the id, if it exists. */
    public Optional<User> findById(Connection connection, long id) throws SQLException {
        return findOne(connection, SELECT_USER + " WHERE id = ?", id);
    }

    /** Locks the account row until the end of the transaction. */
    public Optional<User> lockById(Connection connection, long id) throws SQLException {
        return findOne(connection, SELECT_USER + " WHERE id = ? FOR UPDATE", id);
    }

    /** Whether the login is taken. */
    public boolean existsByUsername(Connection connection, String username) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT 1 FROM users WHERE username = ?")) {
            statement.setString(1, username);
            try (ResultSet row = statement.executeQuery()) {
                return row.next();
            }
        }
    }

    /** Number of accounts. */
    public long count(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT COUNT(*) FROM users");
             ResultSet row = statement.executeQuery()) {
            row.next();
            return row.getLong(1);
        }
    }

    /** Counts active administrators and locks their rows until the transaction ends. */
    public int countActiveAdminsForUpdate(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id FROM users WHERE role = ? AND active = TRUE FOR UPDATE")) {
            statement.setString(1, Role.ADMIN.name());
            try (ResultSet rows = statement.executeQuery()) {
                int count = 0;
                while (rows.next()) {
                    count++;
                }
                return count;
            }
        }
    }

    /** Adds an active account and returns its id. */
    public long insert(Connection connection, String username, String passwordHash, String fullName, Role role)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO users (username, password_hash, full_name, role) VALUES (?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, username);
            statement.setString(2, passwordHash);
            statement.setString(3, fullName);
            statement.setString(4, role.name());
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    /** Changes the account's role. */
    public void updateRole(Connection connection, long id, Role role) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("UPDATE users SET role = ? WHERE id = ?")) {
            statement.setString(1, role.name());
            statement.setLong(2, id);
            statement.executeUpdate();
        }
    }

    /** Activates or deactivates the account. */
    public void updateActive(Connection connection, long id, boolean active) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("UPDATE users SET active = ? WHERE id = ?")) {
            statement.setBoolean(1, active);
            statement.setLong(2, id);
            statement.executeUpdate();
        }
    }

    private static Optional<User> findOne(Connection connection, String sql, long id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(map(row)) : Optional.empty();
            }
        }
    }

    private static User map(ResultSet row) throws SQLException {
        return new User(
                row.getLong("id"),
                row.getString("username"),
                row.getString("full_name"),
                Role.valueOf(row.getString("role")),
                row.getBoolean("active"),
                row.getObject("created_at", LocalDateTime.class));
    }
}
