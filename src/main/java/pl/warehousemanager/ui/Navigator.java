package pl.warehousemanager.ui;

import javafx.fxml.FXMLLoader;
import javafx.geometry.Rectangle2D;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Screen;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.util.Callback;

import java.io.IOException;
import java.io.UncheckedIOException;

/** Loads FXML views (controllers come from the factory) and switches the window's screen. */
public final class Navigator {

    /** Creates a view's controller with the services it needs. */
    @FunctionalInterface
    public interface ControllerFactory {
        /** A controller of the type for a view the navigator loads. */
        Object create(Class<?> type, Navigator navigator);
    }

    static final String APP_TITLE = "Stash - Warehouse Manager";
    private static final double WIDTH = 1440;
    private static final double HEIGHT = 900;
    private static final double MIN_WIDTH = 1000;
    private static final double MIN_HEIGHT = 640;
    private static final double TITLE_BAR = 40;

    private final Stage stage;
    private final ControllerFactory controllers;

    /** Navigator showing its screens in the window. */
    public Navigator(Stage stage, ControllerFactory controllers) {
        this.stage = stage;
        this.controllers = controllers;
    }

    /** Shows the login screen. */
    public void showLogin() {
        showScreen(View.LOGIN);
    }

    /** Shows the main window. */
    public void showMain() {
        showScreen(View.MAIN);
    }

    /** Loads a view so that a screen, e.g. the main window, can place it in its own layout. */
    public Parent load(View view) {
        return load(view, type -> controllers.create(type, this));
    }

    /** Loads a view with a controller prepared by the caller, e.g. one view used with different settings. */
    public Parent load(View view, Object controller) {
        return load(view, type -> type.isInstance(controller) ? controller : controllers.create(type, this));
    }

    /** Creates a view's controller, e.g. to give it a starting setting before {@link #load(View, Object)}. */
    public <T> T controller(Class<T> type) {
        return type.cast(controllers.create(type, this));
    }

    /** Prepares a window over the main one, blocking it until closed, sized to fit the screen; the caller shows it. */
    public Stage modalWindow(View view, Object controller, double width, double height) {
        Rectangle2D screen = Screen.getPrimary().getVisualBounds();
        Scene scene = new Scene(load(view, controller), Math.min(width, screen.getWidth()),
                Math.min(height, screen.getHeight() - TITLE_BAR));
        scene.getStylesheets().add(Styles.STYLESHEET);
        Stage window = new Stage();
        window.initOwner(stage);
        window.initModality(Modality.WINDOW_MODAL);
        window.setScene(scene);
        window.setTitle(APP_TITLE);
        window.getIcons().setAll(Icons.appLogo());
        return window;
    }

    private Parent load(View view, Callback<Class<?>, Object> controllerFactory) {
        FXMLLoader loader = new FXMLLoader(Navigator.class.getResource(view.fxml()));
        loader.setControllerFactory(controllerFactory);
        try {
            return loader.load();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot load view " + view, e);
        }
    }

    private void showScreen(View view) {
        Parent root = load(view);
        if (stage.getScene() == null) {
            Rectangle2D screen = Screen.getPrimary().getVisualBounds();
            Scene scene = new Scene(root, Math.min(WIDTH, screen.getWidth()),
                    Math.min(HEIGHT, screen.getHeight() - TITLE_BAR));
            scene.getStylesheets().add(Styles.STYLESHEET);
            stage.setScene(scene);
            stage.setMinWidth(MIN_WIDTH);
            stage.setMinHeight(MIN_HEIGHT);
            stage.setTitle(APP_TITLE);
            stage.getIcons().setAll(Icons.appLogo());
        } else {
            stage.getScene().setRoot(root);
        }
    }
}
