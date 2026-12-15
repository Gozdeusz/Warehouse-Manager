package pl.warehousemanager.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pl.warehousemanager.repository.TransactionRunner;
import pl.warehousemanager.repository.UserRepository;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Fills a database without users: always the main administrator, in demo mode also the demo data. */
public final class InitialDataLoader {

    private static final Logger log = LoggerFactory.getLogger(InitialDataLoader.class);
    private static final String MAIN_ADMIN_SCRIPT = "/db/seed/initial_admin.sql";
    private static final String DEMO_SCRIPT = "/db/seed/demo_data.sql";

    private final TransactionRunner transactions;
    private final UserRepository users;
    private final String demoScript;

    public InitialDataLoader(TransactionRunner transactions, UserRepository users) {
        this(transactions, users, DEMO_SCRIPT);
    }

    /** With other data in place of the demo data, e.g. the small set the integration tests are written for. */
    public InitialDataLoader(TransactionRunner transactions, UserRepository users, String demoScript) {
        this.transactions = transactions;
        this.users = users;
        this.demoScript = demoScript;
    }

    public boolean loadIfEmpty(boolean demo) {
        boolean loaded = transactions.inTransaction(connection -> {
            if (users.count(connection) > 0) {
                return false;
            }
            runScript(connection, MAIN_ADMIN_SCRIPT);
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
