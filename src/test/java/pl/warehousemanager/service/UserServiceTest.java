package pl.warehousemanager.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mindrot.jbcrypt.BCrypt;
import org.mockito.ArgumentCaptor;
import pl.warehousemanager.exception.AuthorizationException;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.Role;
import pl.warehousemanager.model.User;
import pl.warehousemanager.repository.UserRepository;
import pl.warehousemanager.testsupport.TestTransactions;

import java.sql.SQLException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class UserServiceTest {

    private static final String PASSWORD = "secret-123";
    private static final User ADMIN = new User(1, "admin", "Główny administrator", Role.ADMIN, true, null);
    private static final User EMPLOYEE = new User(2, "jkowalski", "Jan Kowalski", Role.EMPLOYEE, true, null);
    private static final User OTHER_ADMIN = new User(3, "kierownik", "Kierownik Magazynu", Role.ADMIN, true, null);

    private final UserRepository users = mock(UserRepository.class);
    private final SessionContext session = new SessionContext();
    private UserService userService;

    @BeforeEach
    void setUp() throws SQLException {
        userService = new UserService(TestTransactions.withMockedConnection(), users, new PasswordHasher(), session);
        session.start(ADMIN);
    }

    @Test
    void employeeCannotManageUsers() {
        session.start(EMPLOYEE);
        assertEveryOperationDenied();
    }

    @Test
    void loggedOutUserCannotManageUsers() {
        session.clear();
        assertEveryOperationDenied();
    }

    @Test
    void addUserStoresOnlyBcryptHashOfPassword() throws SQLException {
        User created = new User(5, "anowak", "Anna Nowak", Role.EMPLOYEE, true, null);
        when(users.insert(any(), any(), any(), any(), any())).thenReturn(5L);
        when(users.findById(any(), eq(5L))).thenReturn(Optional.of(created));

        assertEquals(created, userService.addUser(" anowak ", " Anna Nowak ", PASSWORD, Role.EMPLOYEE));

        ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        verify(users).insert(any(), eq("anowak"), hash.capture(), eq("Anna Nowak"), eq(Role.EMPLOYEE));
        assertNotEquals(PASSWORD, hash.getValue());
        assertTrue(BCrypt.checkpw(PASSWORD, hash.getValue()));
    }

    @Test
    void addUserRejectsInvalidInput() {
        assertInvalidNewUser("ab", "Anna Nowak", PASSWORD, Role.EMPLOYEE);
        assertInvalidNewUser("anna nowak", "Anna Nowak", PASSWORD, Role.EMPLOYEE);
        assertInvalidNewUser("anowak", " ", PASSWORD, Role.EMPLOYEE);
        assertInvalidNewUser("anowak", "Anna Nowak", "short", Role.EMPLOYEE);
        assertInvalidNewUser("anowak", "Anna Nowak", PASSWORD, null);
        verifyNoInteractions(users);
    }

    @Test
    void addUserRejectsTakenLogin() throws SQLException {
        when(users.existsByUsername(any(), eq("jkowalski"))).thenReturn(true);

        assertThrows(ValidationException.class,
                () -> userService.addUser("jkowalski", "Jan Kowalski", PASSWORD, Role.EMPLOYEE));
        verify(users, never()).insert(any(), any(), any(), any(), any());
    }

    @Test
    void addUserTurnsDuplicateKeyErrorIntoValidationError() throws SQLException {
        when(users.insert(any(), any(), any(), any(), any()))
                .thenThrow(new SQLException("Duplicate entry", "23000", 1062));

        assertThrows(ValidationException.class,
                () -> userService.addUser("jkowalski", "Jan Kowalski", PASSWORD, Role.EMPLOYEE));
    }

    @Test
    void lastActiveAdminCannotBeDeactivatedOrLoseRole() throws SQLException {
        stored(ADMIN, 1);

        assertThrows(ValidationException.class, () -> userService.setActive(ADMIN.id(), false));
        assertThrows(ValidationException.class, () -> userService.changeRole(ADMIN.id(), Role.EMPLOYEE));

        verify(users, never()).updateActive(any(), anyLong(), anyBoolean());
        verify(users, never()).updateRole(any(), anyLong(), any());
        assertEquals(Optional.of(ADMIN), session.currentUser());
    }

    @Test
    void adminCanBeDeactivatedWhileAnotherAdminIsActive() throws SQLException {
        stored(OTHER_ADMIN, 2);

        assertFalse(userService.setActive(OTHER_ADMIN.id(), false).active());
        verify(users).updateActive(any(), eq(OTHER_ADMIN.id()), eq(false));
    }

    @Test
    void employeeCanBecomeAdmin() throws SQLException {
        stored(EMPLOYEE, 1);

        assertEquals(Role.ADMIN, userService.changeRole(EMPLOYEE.id(), Role.ADMIN).role());
        verify(users).updateRole(any(), eq(EMPLOYEE.id()), eq(Role.ADMIN));
    }

    @Test
    void deactivatingOwnAccountEndsSession() throws SQLException {
        stored(ADMIN, 2);

        userService.setActive(ADMIN.id(), false);

        assertTrue(session.currentUser().isEmpty());
    }

    @Test
    void losingOwnAdminRoleIsReflectedInSession() throws SQLException {
        stored(ADMIN, 2);

        userService.changeRole(ADMIN.id(), Role.EMPLOYEE);

        assertTrue(session.currentUser().isPresent());
        assertFalse(session.isAdmin());
    }

    private void stored(User user, int activeAdmins) throws SQLException {
        when(users.countActiveAdminsForUpdate(any())).thenReturn(activeAdmins);
        when(users.lockById(any(), eq(user.id()))).thenReturn(Optional.of(user));
    }

    private void assertInvalidNewUser(String username, String fullName, String password, Role role) {
        assertThrows(ValidationException.class, () -> userService.addUser(username, fullName, password, role));
    }

    private void assertEveryOperationDenied() {
        assertThrows(AuthorizationException.class, userService::findAll);
        assertThrows(AuthorizationException.class,
                () -> userService.addUser("anowak", "Anna Nowak", PASSWORD, Role.EMPLOYEE));
        assertThrows(AuthorizationException.class, () -> userService.changeRole(ADMIN.id(), Role.EMPLOYEE));
        assertThrows(AuthorizationException.class, () -> userService.setActive(ADMIN.id(), false));
        verifyNoInteractions(users);
    }
}
