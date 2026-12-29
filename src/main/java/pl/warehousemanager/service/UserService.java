package pl.warehousemanager.service;

import pl.warehousemanager.exception.DataAccessException;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.Role;
import pl.warehousemanager.model.User;
import pl.warehousemanager.repository.TransactionRunner;
import pl.warehousemanager.repository.UserRepository;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.regex.Pattern;

/** User accounts. Every operation is for administrators only. */
public class UserService {

    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9._-]{3,50}");
    private static final int MAX_FULL_NAME_LENGTH = 100;
    /** Shortest password of every account, also of the main administrator created on an empty database. */
    public static final int MIN_PASSWORD_LENGTH = 8;
    /** Longest password: BCrypt uses only its first 72 bytes. */
    public static final int MAX_PASSWORD_LENGTH = 72;
    private static final String USERNAME_TAKEN = "Login jest już zajęty.";

    private final TransactionRunner transactions;
    private final UserRepository users;
    private final PasswordHasher passwordHasher;
    private final SessionContext session;

    public UserService(TransactionRunner transactions, UserRepository users, PasswordHasher passwordHasher,
                       SessionContext session) {
        this.transactions = transactions;
        this.users = users;
        this.passwordHasher = passwordHasher;
        this.session = session;
    }

    /** All accounts. */
    public List<User> findAll() {
        session.requireAdmin();
        return transactions.inTransaction(users::findAll);
    }

    /** Creates an active account; the password is saved as a BCrypt hash. */
    public User addUser(String username, String fullName, String password, Role role) {
        session.requireAdmin();
        String login = strip(username);
        String name = strip(fullName);
        validateNewUser(login, name, password, role);
        String passwordHash = passwordHasher.hash(password);
        try {
            return transactions.inTransaction(connection -> {
                if (users.existsByUsername(connection, login)) {
                    throw new ValidationException(USERNAME_TAKEN);
                }
                long id = users.insert(connection, login, passwordHash, name, role);
                return users.findById(connection, id).orElseThrow();
            });
        } catch (DataAccessException e) {
            if (e.isDuplicateKey()) {
                throw new ValidationException(USERNAME_TAKEN);
            }
            throw e;
        }
    }

    /** Changes an account's role; the last active administrator keeps it. */
    public User changeRole(long userId, Role newRole) {
        session.requireAdmin();
        if (newRole == null) {
            throw new ValidationException("Wybierz rolę.");
        }
        User changed = transactions.inTransaction(connection -> {
            int activeAdmins = users.countActiveAdminsForUpdate(connection);
            User target = lockUser(connection, userId);
            if (target.role() == newRole) {
                return target;
            }
            if (isLastActiveAdmin(target, activeAdmins)) {
                throw new ValidationException("Nie można zmienić roli ostatniego aktywnego administratora.");
            }
            users.updateRole(connection, userId, newRole);
            return target.withRole(newRole);
        });
        session.refresh(changed);
        return changed;
    }

    /** Activates or deactivates an account; the last active administrator stays active. */
    public User setActive(long userId, boolean active) {
        session.requireAdmin();
        User changed = transactions.inTransaction(connection -> {
            int activeAdmins = users.countActiveAdminsForUpdate(connection);
            User target = lockUser(connection, userId);
            if (target.active() == active) {
                return target;
            }
            if (!active && isLastActiveAdmin(target, activeAdmins)) {
                throw new ValidationException("Nie można dezaktywować ostatniego aktywnego administratora.");
            }
            users.updateActive(connection, userId, active);
            return target.withActive(active);
        });
        session.refresh(changed);
        return changed;
    }

    private User lockUser(Connection connection, long userId) throws SQLException {
        return users.lockById(connection, userId)
                .orElseThrow(() -> new ValidationException("Nie znaleziono użytkownika. Odśwież listę."));
    }

    private static boolean isLastActiveAdmin(User user, int activeAdmins) {
        return user.isAdmin() && user.active() && activeAdmins <= 1;
    }

    private static void validateNewUser(String username, String fullName, String password, Role role) {
        if (!USERNAME.matcher(username).matches()) {
            throw new ValidationException(
                    "Login musi mieć od 3 do 50 znaków: litery bez polskich znaków, cyfry, kropka, "
                            + "podkreślnik lub myślnik.");
        }
        if (fullName.isEmpty()) {
            throw new ValidationException("Podaj imię i nazwisko.");
        }
        if (fullName.length() > MAX_FULL_NAME_LENGTH) {
            throw new ValidationException("Imię i nazwisko może mieć najwyżej 100 znaków.");
        }
        if (password == null || password.length() < MIN_PASSWORD_LENGTH || password.length() > MAX_PASSWORD_LENGTH) {
            throw new ValidationException("Hasło musi mieć od 8 do 72 znaków.");
        }
        if (role == null) {
            throw new ValidationException("Wybierz rolę.");
        }
    }

    private static String strip(String value) {
        return value == null ? "" : value.strip();
    }
}
