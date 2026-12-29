package pl.warehousemanager.exception;

/** Another transaction held the same rows (deadlock or lock wait timeout); the whole operation was rolled back. */
public class ConcurrentChangeException extends BusinessException {

    /** Wraps the database error that ended the transaction. */
    public ConcurrentChangeException(Throwable cause) {
        super("Inna osoba w tej chwili zmieniała dane. Odśwież i spróbuj ponownie.", cause);
    }
}
