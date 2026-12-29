package pl.warehousemanager.exception;

/** Wrong or missing input; the message names the field to correct. */
public class ValidationException extends BusinessException {

    /** Creates the exception with a message for the user. */
    public ValidationException(String message) {
        super(message);
    }
}
