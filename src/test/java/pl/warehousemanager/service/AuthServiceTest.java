package pl.warehousemanager.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mindrot.jbcrypt.BCrypt;
import pl.warehousemanager.exception.AuthenticationException;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.Role;
import pl.warehousemanager.model.User;
import pl.warehousemanager.repository.UserRepository;
import pl.warehousemanager.repository.UserRepository.Credentials;
import pl.warehousemanager.testsupport.TestTransactions;

import java.sql.SQLException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AuthServiceTest {

    private static final String PASSWORD = "secret-123";
    private static final String PASSWORD_HASH = BCrypt.hashpw(PASSWORD, BCrypt.gensalt(4));
    private static final User JAN = new User(2, "jkowalski", "Jan Kowalski", Role.EMPLOYEE, true, null);

    private final UserRepository users = mock(UserRepository.class);
    private final SessionContext session = new SessionContext();
    private AuthService authService;

    @BeforeEach
    void setUp() throws SQLException {
        authService = new AuthService(TestTransactions.withMockedConnection(), users, new PasswordHasher(), session);
    }

    @Test
    void correctPasswordStartsSession() throws SQLException {
        stored(JAN);

        assertEquals(JAN, authService.login(" jkowalski ", PASSWORD));
        assertEquals(Optional.of(JAN), session.currentUser());
    }

    @Test
    void wrongPasswordIsRejected() throws SQLException {
        stored(JAN);

        assertThrows(AuthenticationException.class, () -> authService.login("jkowalski", "wrong-password"));
        assertTrue(session.currentUser().isEmpty());
    }

    @Test
    void unknownUserIsRejected() throws SQLException {
        when(users.findCredentials(any(), any())).thenReturn(Optional.empty());

        assertThrows(AuthenticationException.class, () -> authService.login("nobody", PASSWORD));
        assertTrue(session.currentUser().isEmpty());
    }

    @Test
    void inactiveAccountIsRejected() throws SQLException {
        stored(JAN.withActive(false));

        assertThrows(AuthenticationException.class, () -> authService.login("jkowalski", PASSWORD));
        assertTrue(session.currentUser().isEmpty());
    }

    @Test
    void missingLoginOrPasswordIsRejectedWithoutQuery() {
        assertThrows(ValidationException.class, () -> authService.login(" ", PASSWORD));
        assertThrows(ValidationException.class, () -> authService.login("jkowalski", ""));
        verifyNoInteractions(users);
    }

    @Test
    void logoutEndsSession() throws SQLException {
        stored(JAN);
        authService.login("jkowalski", PASSWORD);

        authService.logout();

        assertTrue(session.currentUser().isEmpty());
    }

    private void stored(User user) throws SQLException {
        when(users.findCredentials(any(), eq(user.username())))
                .thenReturn(Optional.of(new Credentials(user, PASSWORD_HASH)));
    }
}
