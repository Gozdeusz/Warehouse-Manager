package pl.warehousemanager.exception;

/** Another transaction held the same rows (deadlock or lock wait timeout); the whole operation was rolled back. */
public class ConcurrentChangeException extends BusinessException {

    public ConcurrentChangeException(Throwable cause) {
        super("Te same dane zmieniała w tej chwili inna osoba. Odśwież widok i spróbuj ponownie.");
        initCause(cause);
    }
}
