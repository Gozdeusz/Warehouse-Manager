package pl.warehousemanager.exception;

/** Expected error whose message (in Polish) is shown to the user. */
public class BusinessException extends RuntimeException {

    /** Creates the exception with a message for the user. */
    public BusinessException(String message) {
        super(message);
    }

    /** Creates the exception with a message for the user and the error behind it. */
    public BusinessException(String message, Throwable cause) {
        super(message, cause);
    }
}
