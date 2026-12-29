package pl.warehousemanager.exception;

/** Nobody is logged in, or the user lacks the role the operation needs. */
public class AuthorizationException extends BusinessException {

    /** Creates the exception with a message for the user. */
    public AuthorizationException(String message) {
        super(message);
    }
}
