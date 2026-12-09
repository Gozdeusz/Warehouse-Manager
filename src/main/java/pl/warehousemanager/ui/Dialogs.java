package pl.warehousemanager.ui;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pl.warehousemanager.exception.BusinessException;
import pl.warehousemanager.exception.DataAccessException;

public final class Dialogs {

    private static final Logger log = LoggerFactory.getLogger(Dialogs.class);

    private Dialogs() {
    }

    public static void showInfo(String message) {
        show(Alert.AlertType.INFORMATION, message);
    }

    public static void showWarning(String message) {
        show(Alert.AlertType.WARNING, message);
    }

    /** Business errors show their own message; technical errors are logged and shown as a general message. */
    public static void showError(Throwable error) {
        if (error instanceof BusinessException) {
            showWarning(error.getMessage());
            return;
        }
        log.error("Operation failed", error);
        show(Alert.AlertType.ERROR, error instanceof DataAccessException
                ? "Błąd bazy danych. Spróbuj ponownie, szczegóły są w logu."
                : "Wystąpił nieoczekiwany błąd. Szczegóły są w logu.");
    }

    /** Asks before an action that cannot be undone; true only when the user chose "Tak". */
    public static boolean confirm(String message) {
        ButtonType yes = new ButtonType("Tak", ButtonBar.ButtonData.YES);
        ButtonType no = new ButtonType("Nie", ButtonBar.ButtonData.NO);
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, message, yes, no);
        alert.setHeaderText(null);
        return alert.showAndWait().filter(yes::equals).isPresent();
    }

    private static void show(Alert.AlertType type, String message) {
        Alert alert = new Alert(type, message);
        alert.setHeaderText(null);
        alert.show();
    }
}
