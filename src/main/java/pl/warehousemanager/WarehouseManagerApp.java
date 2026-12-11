package pl.warehousemanager;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pl.warehousemanager.config.AppConfig;
import pl.warehousemanager.config.AppContext;
import pl.warehousemanager.ui.Dialogs;
import pl.warehousemanager.ui.Navigator;
import pl.warehousemanager.ui.Styles;

import java.nio.file.Path;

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
            log.error("Application startup failed", e);
            startupError = e;
        }
    }

    @Override
    public void start(Stage stage) {
        if (startupError != null) {
            Alert alert = new Alert(Alert.AlertType.ERROR, "Nie udało się uruchomić aplikacji. "
                    + "Sprawdź plik application.properties i połączenie z bazą danych. Szczegóły są w logu.");
            alert.setHeaderText(null);
            alert.showAndWait();
            Platform.exit();
            return;
        }
        Thread.currentThread().setUncaughtExceptionHandler((thread, error) -> Dialogs.showError(error));
        Styles.loadFonts();
        new Navigator(stage, context::createController).showLogin();
        stage.show();
    }

    @Override
    public void stop() {
        if (context != null) {
            context.close();
        }
    }
}
