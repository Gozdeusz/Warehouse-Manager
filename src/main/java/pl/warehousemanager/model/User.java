package pl.warehousemanager.model;

import java.time.LocalDateTime;

/** A user account, without its password. */
public record User(long id, String username, String fullName, Role role, boolean active, LocalDateTime createdAt) {

    /** Whether the account has the administrator role. */
    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    /** The same account with another role. */
    public User withRole(Role newRole) {
        return new User(id, username, fullName, newRole, active, createdAt);
    }

    /** The same account, activated or deactivated. */
    public User withActive(boolean newActive) {
        return new User(id, username, fullName, role, newActive, createdAt);
    }
}
