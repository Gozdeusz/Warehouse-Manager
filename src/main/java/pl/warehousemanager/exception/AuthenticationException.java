package pl.warehousemanager.exception;

/** Wrong login or password, or an inactive account. */
public class AuthenticationException extends BusinessException {

    /** Creates the exception with a message for the user. */
    public AuthenticationException(String message) {
        super(message);
    }
}
