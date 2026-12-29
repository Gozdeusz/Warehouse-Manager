package pl.warehousemanager.exception;

import java.sql.SQLException;

/** Technical database error: details go to the log, not to the user. */
public class DataAccessException extends RuntimeException {

    private static final int MYSQL_DUPLICATE_ENTRY = 1062;

    /** Wraps a failed database operation. */
    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }

    /** Whether a UNIQUE constraint rejected the change, e.g. two users saving the same name at once. */
    public boolean isDuplicateKey() {
        return getCause() instanceof SQLException e && e.getErrorCode() == MYSQL_DUPLICATE_ENTRY;
    }
}
