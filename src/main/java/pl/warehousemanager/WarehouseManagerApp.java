package pl.warehousemanager;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pl.warehousemanager.config.AppConfig;
import pl.warehousemanager.config.AppContext;
import pl.warehousemanager.ui.Dialogs;
import pl.warehousemanager.ui.Navigator;
import pl.warehousemanager.ui.Styles;

import java.nio.file.Path;

/**
 * The JavaFX application: reads {@code application.properties}, starts the {@link AppContext} and shows the login
 * screen. A failed start ends with a message pointing to the log.
 */
public class WarehouseManagerApp extends Application {

    private static final Logger log = LoggerFactory.getLogger(WarehouseManagerApp.class);
    private static final Path CONFIG_FILE = Path.of("application.properties");

    private volatile AppContext context;
    private volatile Exception startupError;

    @Override
    public void init() {
        try {
            context = AppContext.start(AppConfig.load(CONFIG_FILE));
        } catch (Exception e) {
            startupError = e;
        }
    }

    @Override
    public void start(Stage stage) {
        Styles.loadFonts();
        if (startupError != null) {
            exitAfter(startupError);
            return;
        }
        Thread.currentThread().setUncaughtExceptionHandler((thread, error) -> Dialogs.showError(error));
        new Navigator(stage, context::createController).showLogin();
        stage.show();
        context.database().whenCompleteAsync((prepared, error) -> {
            if (error != null) {
                exitAfter(error);
            }
        }, Platform::runLater);
    }

    /** The database may fail with the login window already open, which does not wait for it. */
    private static void exitAfter(Throwable error) {
        log.error("Application startup failed", error);
        Dialogs.showErrorAndWait("Nie udało się uruchomić aplikacji. "
                + "Sprawdź plik application.properties i połączenie z bazą danych. Szczegóły: logs/stash.log.");
        Platform.exit();
    }

    @Override
    public void stop() {
        if (context != null) {
            context.close();
        }
    }
}
