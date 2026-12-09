package pl.warehousemanager.ui;

import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import javafx.util.Callback;

import java.io.IOException;
import java.io.UncheckedIOException;

/** Loads FXML views (controllers come from the factory) and switches the window's screen. */
public final class Navigator {

    @FunctionalInterface
    public interface ControllerFactory {
        Object create(Class<?> type, Navigator navigator);
    }

    private static final String APP_TITLE = "Warehouse Manager";
    private static final double WIDTH = 1024;
    private static final double HEIGHT = 768;

    private final Stage stage;
    private final ControllerFactory controllers;

    public Navigator(Stage stage, ControllerFactory controllers) {
        this.stage = stage;
        this.controllers = controllers;
    }

    public void showLogin() {
        showScreen(View.LOGIN);
    }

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
            stage.setScene(new Scene(root, WIDTH, HEIGHT));
        } else {
            stage.getScene().setRoot(root);
        }
        stage.setTitle(APP_TITLE + " - " + view.title());
    }
}
