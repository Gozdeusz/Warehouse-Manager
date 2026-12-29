package pl.warehousemanager.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pl.warehousemanager.model.Role;
import pl.warehousemanager.repository.TransactionRunner;
import pl.warehousemanager.repository.UserRepository;
import pl.warehousemanager.service.PasswordHasher;
import pl.warehousemanager.service.UserService;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Fills a database without users: always the main administrator "admin" with the password from
 * {@code app.admin.password}, in demo mode also the demo data.
 */
public final class InitialDataLoader {

    private static final Logger log = LoggerFactory.getLogger(InitialDataLoader.class);
    private static final String MAIN_ADMIN = "admin";
    private static final String MAIN_ADMIN_NAME = "Główny administrator";
    private static final String DEMO_SCRIPT = "/db/seed/demo_data.sql";

    private final TransactionRunner transactions;
    private final UserRepository users;
    private final PasswordHasher passwordHasher = new PasswordHasher();
    private final String demoScript;

    /** Loader with the demo data of the application. */
    public InitialDataLoader(TransactionRunner transactions, UserRepository users) {
        this(transactions, users, DEMO_SCRIPT);
    }

    /** With other data in place of the demo data, e.g. the small set the integration tests are written for. */
    public InitialDataLoader(TransactionRunner transactions, UserRepository users, String demoScript) {
        this.transactions = transactions;
        this.users = users;
        this.demoScript = demoScript;
    }

    /** Returns false and needs no password when the database already has users. */
    public boolean loadIfEmpty(String adminPassword, boolean demo) {
        boolean loaded = transactions.inTransaction(connection -> {
            if (users.count(connection) > 0) {
                return false;
            }
            users.insert(connection, MAIN_ADMIN, passwordHasher.hash(checked(adminPassword)), MAIN_ADMIN_NAME,
                    Role.ADMIN);
            if (demo) {
                runScript(connection, demoScript);
            }
            return true;
        });
        if (loaded) {
            log.info("Initial data loaded (demo: {})", demo);
        }
        return loaded;
    }

    private static String checked(String adminPassword) {
        if (adminPassword == null || adminPassword.isBlank()) {
            throw new IllegalStateException("Set app.admin.password in application.properties:"
                    + " the main administrator is created with it on an empty database");
        }
        if (adminPassword.length() < UserService.MIN_PASSWORD_LENGTH
                || adminPassword.length() > UserService.MAX_PASSWORD_LENGTH) {
            throw new IllegalStateException("app.admin.password must have " + UserService.MIN_PASSWORD_LENGTH
                    + " to " + UserService.MAX_PASSWORD_LENGTH + " characters");
        }
        return adminPassword;
    }

    /** Splits a script into statements; each statement must end with ';' at the end of a line. */
    static List<String> statements(String script) {
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String line : script.split("\\R")) {
            String trimmed = line.strip();
            if (trimmed.isEmpty() || trimmed.startsWith("--")) {
                continue;
            }
            current.append(line).append('\n');
            if (trimmed.endsWith(";")) {
                String sql = current.toString().strip();
                statements.add(sql.substring(0, sql.length() - 1));
                current.setLength(0);
            }
        }
        if (!current.isEmpty()) {
            statements.add(current.toString().strip());
        }
        return statements;
    }

    private static void runScript(Connection connection, String resource) throws SQLException {
        for (String sql : statements(readResource(resource))) {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.executeUpdate();
            }
        }
    }

    private static String readResource(String resource) {
        try (InputStream input = InitialDataLoader.class.getResourceAsStream(resource)) {
            if (input == null) {
                throw new IllegalStateException("Missing resource " + resource);
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + resource, e);
        }
    }
}
