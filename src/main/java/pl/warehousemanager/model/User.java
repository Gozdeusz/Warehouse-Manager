package pl.warehousemanager.model;

import java.time.LocalDateTime;

public record User(long id, String username, String fullName, Role role, boolean active, LocalDateTime createdAt) {

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    public User withRole(Role newRole) {
        return new User(id, username, fullName, newRole, active, createdAt);
    }

    public User withActive(boolean newActive) {
        return new User(id, username, fullName, role, newActive, createdAt);
    }
}
