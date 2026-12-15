package pl.warehousemanager.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pl.warehousemanager.model.Role;
import pl.warehousemanager.model.User;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SessionContextTest {

    private static final User ADMIN = new User(1, "admin", "Administrator", Role.ADMIN, true, null);
    private static final User JAN = new User(2, "jkowalski", "Jan Kowalski", Role.EMPLOYEE, true, null);

    private final SessionContext session = new SessionContext();

    @BeforeEach
    void logIn() {
        session.start(ADMIN);
    }

    @Test
    void followsOnlyChangesOfLoggedInUser() {
        session.refresh(JAN);
        assertEquals(Optional.of(ADMIN), session.currentUser());

        User employee = ADMIN.withRole(Role.EMPLOYEE);
        session.refresh(employee);
        assertEquals(Optional.of(employee), session.currentUser());

        session.refresh(employee.withActive(false));
        assertEquals(Optional.empty(), session.currentUser());
    }

    /** A change of the user's own account ends in the background, where it may meet a click on "Wyloguj" (E-43). */
    @Test
    void logoutDuringChangeOfAccountIsFinal() {
        User changed = mock(User.class);
        when(changed.id()).thenReturn(ADMIN.id());
        when(changed.active()).thenAnswer(call -> {
            session.clear(); // here the session has been read and not changed yet
            return true;
        });

        session.refresh(changed);

        assertEquals(Optional.empty(), session.currentUser());
    }
}
