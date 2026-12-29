package pl.warehousemanager;

import javafx.application.Application;

/** Launcher that does not extend Application, so the app also starts from the classpath (no module-info). */
public final class Main {

    private Main() {
    }

    /** Starts the JavaFX application. */
    public static void main(String[] args) {
        Application.launch(WarehouseManagerApp.class, args);
    }
}
