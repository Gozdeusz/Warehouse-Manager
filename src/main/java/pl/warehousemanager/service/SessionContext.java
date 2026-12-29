package pl.warehousemanager.service;

import pl.warehousemanager.exception.AuthorizationException;
import pl.warehousemanager.model.User;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/** The logged-in user. Only services change it; role checks for business operations happen here. */
public class SessionContext {

    private final AtomicReference<User> currentUser = new AtomicReference<>();

    /** The logged-in user, if any. */
    public Optional<User> currentUser() {
        return Optional.ofNullable(currentUser.get());
    }

    /** Whether an administrator is logged in. */
    public boolean isAdmin() {
        User user = currentUser.get();
        return user != null && user.isAdmin();
    }

    /** The logged-in user; nobody logged in ends with an exception for the user. */
    public User requireUser() {
        User user = currentUser.get();
        if (user == null) {
            throw new AuthorizationException("Zaloguj się, aby wykonać tę operację.");
        }
        return user;
    }

    /** The logged-in administrator; another user ends with an exception for the user. */
    public User requireAdmin() {
        User user = requireUser();
        if (!user.isAdmin()) {
            throw new AuthorizationException("Brak uprawnień administratora.");
        }
        return user;
    }

    void start(User user) {
        currentUser.set(user);
    }

    void clear() {
        currentUser.set(null);
    }

    /**
     * Keeps the session in step when the logged-in user's own account was changed. Read and written as one operation,
     * so that it cannot undo a logout at the same moment.
     */
    void refresh(User changed) {
        currentUser.updateAndGet(user -> {
            if (user == null || user.id() != changed.id()) {
                return user;
            }
            return changed.active() ? changed : null;
        });
    }
}
