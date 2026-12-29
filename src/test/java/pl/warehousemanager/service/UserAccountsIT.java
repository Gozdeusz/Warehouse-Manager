package pl.warehousemanager.service;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.mindrot.jbcrypt.BCrypt;
import pl.warehousemanager.config.InitialDataLoader;
import pl.warehousemanager.exception.AuthenticationException;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.Role;
import pl.warehousemanager.model.User;
import pl.warehousemanager.repository.TransactionRunner;
import pl.warehousemanager.repository.UserRepository;
import pl.warehousemanager.testsupport.TestDatabase;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class UserAccountsIT {

    private static final String PASSWORD = "Test-password-1";
    private static final Pattern BCRYPT_HASH = Pattern.compile("\\$2a\\$10\\$[./A-Za-z0-9]{53}");

    private final UserRepository users = new UserRepository();
    private TestDatabase database;
    private TransactionRunner transactions;
    private SessionContext session;
    private AuthService authService;
    private UserService userService;

    @BeforeAll
    void openDatabase() throws IOException, SQLException {
        database = TestDatabase.open();
        transactions = new TransactionRunner(database.dataSource());
    }

    @AfterAll
    void closeDatabase() {
        database.close();
    }

    @BeforeEach
    void loadDemoDataIntoEmptyDatabase() {
        database.recreateSchema();
        assertTrue(new InitialDataLoader(transactions, users, TestDatabase.DATA_SCRIPT)
                .loadIfEmpty(TestDatabase.ADMIN_PASSWORD, true));
        session = new SessionContext();
        PasswordHasher passwordHasher = new PasswordHasher();
        authService = new AuthService(transactions, users, passwordHasher, session);
        userService = new UserService(transactions, users, passwordHasher, session);
    }

    @Test
    void loadsMainAdminAndTwoDemoEmployeesOnlyIntoEmptyDatabase() {
        assertFalse(new InitialDataLoader(transactions, users, TestDatabase.DATA_SCRIPT)
                .loadIfEmpty(TestDatabase.ADMIN_PASSWORD, true));

        actAsMainAdmin();
        Map<String, Role> roles = userService.findAll().stream()
                .collect(Collectors.toMap(User::username, User::role));
        assertEquals(Map.of("admin", Role.ADMIN, "jkowalski", Role.EMPLOYEE, "anowak", Role.EMPLOYEE), roles);
    }

    @Test
    void withoutDemoModeLoadsOnlyMainAdmin() {
        database.recreateSchema();
        assertTrue(new InitialDataLoader(transactions, users).loadIfEmpty(TestDatabase.ADMIN_PASSWORD, false));

        actAsMainAdmin();
        assertEquals(1, userService.findAll().size());
    }

    @Test
    void mainAdminLogsInWithConfiguredPassword() {
        assertEquals(Role.ADMIN, authService.login("admin", TestDatabase.ADMIN_PASSWORD).role());
    }

    @Test
    void emptyDatabaseNeedsAdminPasswordOfAllowedLength() {
        database.recreateSchema();
        InitialDataLoader loader = new InitialDataLoader(transactions, users);

        assertThrows(IllegalStateException.class, () -> loader.loadIfEmpty(null, false));
        assertThrows(IllegalStateException.class, () -> loader.loadIfEmpty(" ", false));
        assertThrows(IllegalStateException.class, () -> loader.loadIfEmpty("7-chars", false));
        assertThrows(IllegalStateException.class, () -> loader.loadIfEmpty("x".repeat(73), false));
        assertEquals(0L, transactions.inTransaction(users::count));
    }

    @Test
    void databaseWithUsersNeedsNoAdminPassword() {
        assertFalse(new InitialDataLoader(transactions, users).loadIfEmpty(null, true));
    }

    @Test
    void storesPasswordsOnlyAsBcryptHashes() throws SQLException {
        actAsMainAdmin();
        userService.addUser("tester", "Test User", PASSWORD, Role.EMPLOYEE);

        Map<String, String> hashes = passwordHashes();
        assertEquals(4, hashes.size());
        hashes.values().forEach(hash -> assertTrue(BCRYPT_HASH.matcher(hash).matches(), hash));
        assertTrue(BCrypt.checkpw(PASSWORD, hashes.get("tester")));
    }

    @Test
    void rejectsLoginWithWrongPasswordOrInactiveAccount() {
        actAsMainAdmin();
        User tester = userService.addUser("tester", "Test User", PASSWORD, Role.EMPLOYEE);
        authService.logout();

        assertThrows(AuthenticationException.class, () -> authService.login("tester", "wrong-password"));
        assertEquals(tester, authService.login("tester", PASSWORD));

        actAsMainAdmin();
        userService.setActive(tester.id(), false);
        authService.logout();

        assertThrows(AuthenticationException.class, () -> authService.login("tester", PASSWORD));
        assertTrue(session.currentUser().isEmpty());
    }

    @Test
    void rejectsDuplicateLoginIgnoringCase() {
        actAsMainAdmin();

        assertThrows(ValidationException.class,
                () -> userService.addUser("JKowalski", "Jan Kowalski", PASSWORD, Role.EMPLOYEE));
        assertEquals(3, userService.findAll().size());
    }

    @Test
    void alwaysKeepsOneActiveAdmin() {
        User admin = actAsMainAdmin();
        assertThrows(ValidationException.class, () -> userService.setActive(admin.id(), false));
        assertThrows(ValidationException.class, () -> userService.changeRole(admin.id(), Role.EMPLOYEE));

        userService.changeRole(find("jkowalski").id(), Role.ADMIN);
        userService.setActive(admin.id(), false);

        assertTrue(session.currentUser().isEmpty());
        assertFalse(find("admin").active());
    }

    private User actAsMainAdmin() {
        User admin = find("admin");
        session.start(admin);
        return admin;
    }

    private User find(String username) {
        return transactions.inTransaction(connection -> users.findCredentials(connection, username))
                .orElseThrow()
                .user();
    }

    private Map<String, String> passwordHashes() throws SQLException {
        Map<String, String> hashes = new HashMap<>();
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement("SELECT username, password_hash FROM users");
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                hashes.put(rows.getString(1), rows.getString(2));
            }
        }
        return hashes;
    }
}
