package pl.warehousemanager.exception;

/** The operation is not allowed in the order's current status. */
public class InvalidOrderStateException extends BusinessException {

    /** Creates the exception with a message for the user. */
    public InvalidOrderStateException(String message) {
        super(message);
    }
}
