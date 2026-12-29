package pl.warehousemanager.ui;

import javafx.concurrent.Task;
import javafx.scene.Node;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Runs a service call off the JavaFX thread. While it runs, the given controls are disabled;
 * the result goes to {@code onSuccess} on the JavaFX thread, an error to {@link Dialogs#showError}.
 */
public final class UiTasks {

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "ui-task");
        thread.setDaemon(true);
        return thread;
    });

    private UiTasks() {
    }

    /** Runs the work in the background; an error is shown in a dialog. */
    public static <T> void run(Callable<T> work, Consumer<T> onSuccess, Node... busyControls) {
        run(work, onSuccess, Dialogs::showError, busyControls);
    }

    /** As above, but the caller decides what happens after an error (e.g. also reloads the data). */
    public static <T> void run(Callable<T> work, Consumer<T> onSuccess, Consumer<Throwable> onError,
                               Node... busyControls) {
        Task<T> task = new Task<>() {
            @Override
            protected T call() throws Exception {
                return work.call();
            }
        };
        setDisabled(busyControls, true);
        task.setOnSucceeded(event -> {
            setDisabled(busyControls, false);
            onSuccess.accept(task.getValue());
        });
        task.setOnFailed(event -> {
            setDisabled(busyControls, false);
            onError.accept(task.getException());
        });
        EXECUTOR.execute(task);
    }

    private static void setDisabled(Node[] controls, boolean disabled) {
        for (Node control : controls) {
            control.setDisable(disabled);
        }
    }
}
