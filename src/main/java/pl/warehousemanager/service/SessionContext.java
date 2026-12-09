package pl.warehousemanager.service;

import pl.warehousemanager.exception.AuthorizationException;
import pl.warehousemanager.model.User;

import java.util.Optional;

/** The logged-in user. Only services change it; role checks for business operations happen here. */
public class SessionContext {

    private volatile User currentUser;

    public Optional<User> currentUser() {
        return Optional.ofNullable(currentUser);
    }

    public boolean isAdmin() {
        User user = currentUser;
        return user != null && user.isAdmin();
    }

    public User requireUser() {
        User user = currentUser;
        if (user == null) {
            throw new AuthorizationException("Zaloguj się, aby wykonać tę operację.");
        }
        return user;
    }

    public User requireAdmin() {
        User user = requireUser();
        if (!user.isAdmin()) {
            throw new AuthorizationException("Brak uprawnień. Ta operacja jest dostępna tylko dla administratora.");
        }
        return user;
    }

    void start(User user) {
        currentUser = user;
    }

    void clear() {
        currentUser = null;
    }

    /** Keeps the session in step when the logged-in user's own account was changed. */
    void refresh(User changed) {
        User user = currentUser;
        if (user != null && user.id() == changed.id()) {
            currentUser = changed.active() ? changed : null;
        }
    }
}
