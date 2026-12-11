package pl.warehousemanager.ui;

import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import pl.warehousemanager.model.OrderStatus;

import java.util.Locale;
import java.util.function.Function;

final class Tables {

    private Tables() {
    }

    /** Shows the given text of each row (records have no JavaFX properties). */
    static <T> void column(TableColumn<T, String> column, Function<T, String> value) {
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
    }

    /** Shows the order status as a coloured label (style classes status-new, status-paid, ...). */
    static <T> void orderStatus(TableColumn<T, OrderStatus> column, Function<T, OrderStatus> status) {
        column.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(status.apply(cell.getValue())));
        column.setCellFactory(c -> new TableCell<>() {
            private final Label label = new Label();

            @Override
            protected void updateItem(OrderStatus value, boolean empty) {
                super.updateItem(value, empty);
                if (empty || value == null) {
                    setGraphic(null);
                    return;
                }
                label.setText(Labels.orderStatus(value));
                label.getStyleClass().setAll("label", "status-pill", "status-" + value.name().toLowerCase(Locale.ROOT));
                setGraphic(label);
            }
        });
    }
}
