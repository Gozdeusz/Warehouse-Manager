package pl.warehousemanager.exception;

/** Not enough available units of a product, or the product cannot be ordered. */
public class InsufficientStockException extends BusinessException {

    /** Creates the exception with a message for the user. */
    public InsufficientStockException(String message) {
        super(message);
    }
}
