package pl.warehousemanager.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pl.warehousemanager.exception.AuthenticationException;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.User;
import pl.warehousemanager.repository.TransactionRunner;
import pl.warehousemanager.repository.UserRepository;
import pl.warehousemanager.repository.UserRepository.Credentials;

/** Logging in and out. */
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final TransactionRunner transactions;
    private final UserRepository users;
    private final PasswordHasher passwordHasher;
    private final SessionContext session;

    public AuthService(TransactionRunner transactions, UserRepository users, PasswordHasher passwordHasher,
                       SessionContext session) {
        this.transactions = transactions;
        this.users = users;
        this.passwordHasher = passwordHasher;
        this.session = session;
    }

    /** Checks the login and password of an active account and starts its session. */
    public User login(String username, String password) {
        String login = username == null ? "" : username.strip();
        if (login.isEmpty() || password == null || password.isEmpty()) {
            throw new ValidationException("Podaj login i hasło.");
        }
        Credentials credentials = transactions.inTransaction(connection -> users.findCredentials(connection, login))
                .filter(found -> passwordHasher.matches(password, found.passwordHash()))
                .orElseThrow(() -> new AuthenticationException("Nieprawidłowy login lub hasło."));
        User user = credentials.user();
        if (!user.active()) {
            throw new AuthenticationException("Konto jest nieaktywne. Skontaktuj się z administratorem.");
        }
        session.start(user);
        log.info("User {} logged in", user.username());
        return user;
    }

    /** Ends the session. */
    public void logout() {
        session.currentUser().ifPresent(user -> log.info("User {} logged out", user.username()));
        session.clear();
    }
}
