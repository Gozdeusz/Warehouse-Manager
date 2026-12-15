package pl.warehousemanager.ui;

import javafx.scene.Node;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.IntFunction;

/**
 * Loads the rows of one list in the background (E-43). Only the latest request shows its rows: an earlier one that took
 * longer, e.g. when the filter was changed twice in a row, can no longer replace them.
 */
final class ListLoader {

    private static final int FIRST_ROWS = 30;

    private final AtomicInteger requests = new AtomicInteger();

    <T> void load(Callable<List<T>> query, Consumer<List<T>> show, Node... busyControls) {
        load(query, show, Dialogs::showError, busyControls);
    }

    <T> void load(Callable<List<T>> query, Consumer<List<T>> show, Consumer<Throwable> onError, Node... busyControls) {
        int request = requests.incrementAndGet();
        UiTasks.run(query, rows -> {
            if (request == requests.get()) {
                show.accept(rows);
            }
        }, error -> {
            if (request == requests.get()) {
                onError.accept(error);
            }
        }, busyControls);
    }

    /** Shows the newest rows at once and the whole list a moment later; the query gets the largest number of rows. */
    <T> void loadInStages(IntFunction<List<T>> newest, Consumer<List<T>> show, Node... busyControls) {
        load(() -> newest.apply(FIRST_ROWS), first -> {
            show.accept(first);
            if (first.size() == FIRST_ROWS) {
                load(() -> newest.apply(Integer.MAX_VALUE), show);
            }
        }, busyControls);
    }
}
