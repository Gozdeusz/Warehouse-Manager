package pl.warehousemanager.exception;

/** Expected error whose message (in Polish) is shown to the user. */
public class BusinessException extends RuntimeException {

    public BusinessException(String message) {
        super(message);
    }
}
