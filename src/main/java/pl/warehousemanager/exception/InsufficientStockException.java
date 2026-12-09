package pl.warehousemanager.exception;

/** Not enough available units of a product, or the product cannot be ordered. */
public class InsufficientStockException extends BusinessException {

    public InsufficientStockException(String message) {
        super(message);
    }
}
