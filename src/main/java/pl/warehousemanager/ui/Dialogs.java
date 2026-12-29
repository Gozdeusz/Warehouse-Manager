package pl.warehousemanager.ui;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.layout.Region;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pl.warehousemanager.exception.BusinessException;
import pl.warehousemanager.exception.DataAccessException;

/** Message and question windows in the application's style. */
public final class Dialogs {

    private static final Logger log = LoggerFactory.getLogger(Dialogs.class);

    private Dialogs() {
    }

    /** Shows a piece of information. */
    public static void showInfo(String message) {
        show(Alert.AlertType.INFORMATION, message);
    }

    /** Shows a warning, e.g. the message of a business error. */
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

    /** Returns once the user has closed the message. */
    public static void showErrorAndWait(String message) {
        prepare(new Alert(Alert.AlertType.ERROR, message)).showAndWait();
    }

    /** Asks before an action that cannot be undone; true only when the user chose "Tak". */
    public static boolean confirm(String message) {
        ButtonType yes = new ButtonType("Tak", ButtonBar.ButtonData.YES);
        ButtonType no = new ButtonType("Nie", ButtonBar.ButtonData.NO);
        Alert alert = prepare(new Alert(Alert.AlertType.CONFIRMATION, message, yes, no));
        return alert.showAndWait().filter(yes::equals).isPresent();
    }

    private static void show(Alert.AlertType type, String message) {
        prepare(new Alert(type, message)).show();
    }

    /** Every message window gets the application's title, logo and style. */
    private static Alert prepare(Alert alert) {
        alert.setTitle(Navigator.APP_TITLE);
        alert.setHeaderText(null);
        ((Stage) alert.getDialogPane().getScene().getWindow()).getIcons().setAll(Icons.appLogo());
        alert.getDialogPane().getStylesheets().add(Styles.STYLESHEET);
        alert.getDialogPane().setMinHeight(Region.USE_PREF_SIZE); // otherwise a long message is cut to one line
        return alert;
    }
}
