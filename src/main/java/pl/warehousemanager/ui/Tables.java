package pl.warehousemanager.ui;

import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import pl.warehousemanager.model.DeliveryStatus;
import pl.warehousemanager.model.OrderStatus;
import pl.warehousemanager.model.Product;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/** Table helpers shared by the views: sorting, number columns, fields and buttons in rows and status labels. */
final class Tables {

    private Tables() {
    }

    /** Shows the given text of each row (records have no JavaFX properties). */
    static <T> void column(TableColumn<T, String> column, Function<T, String> value) {
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
    }

    /** Shows a number of each row as the given text, sorted by the number: 119,00 before 1099,00. */
    static <T, N extends Number> void number(TableColumn<T, N> column, Function<T, N> value, Function<N, String> text) {
        column.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(value.apply(cell.getValue())));
        column.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(N number, boolean empty) {
                super.updateItem(number, empty);
                setText(empty ? null : text.apply(number));
            }
        });
    }

    /**
     * Shows the list in the table and sorts it after a click on a column heading. The order is kept when the
     * list is loaded again or filtered; the third click brings back the order of the list.
     */
    static <T> void rows(TableView<T> table, ObservableList<T> list) {
        SortedList<T> sorted = new SortedList<>(list);
        sorted.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sorted);
    }

    /** True for a list neither sorted nor searched: the first rows loaded are then the first ones shown. */
    static boolean inLoadedOrder(TableView<?> table, TextField search) {
        return table.getSortOrder().isEmpty() && search.getText().isBlank();
    }

    /** Shows the rows just loaded in a short table, in the order already chosen with a column heading. */
    static <T> void replaceRows(TableView<T> table, List<T> rows) {
        table.getItems().setAll(rows);
        table.sort();
    }

    /** Narrows the rows, with every letter typed into the field, to those whose name or SKU contains the text. */
    static <T> void search(TextField field, FilteredList<T> rows, Function<T, String> name, Function<T, String> sku) {
        field.textProperty().addListener((observable, previous, text) -> {
            String query = text == null ? "" : text.strip().toLowerCase(Locale.ROOT);
            rows.setPredicate(row -> name.apply(row).toLowerCase(Locale.ROOT).contains(query)
                    || sku.apply(row).toLowerCase(Locale.ROOT).contains(query));
        });
    }

    /**
     * A field in every row of a product list. The typed text is kept by product id while the list is filtered, scrolled
     * or refreshed; the window removes it once the product is added.
     */
    static void field(TableColumn<Product, Product> column, Map<Long, String> typed, String prompt,
                      Consumer<Product> onEnter, Predicate<Product> disabled) {
        column.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue()));
        column.setCellFactory(c -> new FieldCell(typed, prompt, onEnter, disabled));
    }

    /** A button in every row, e.g. "+" of a product. */
    static <T> void button(TableColumn<T, T> column, String text, String tooltip, Consumer<T> action,
                           Predicate<T> disabled) {
        column.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue()));
        column.setCellFactory(c -> new TableCell<>() {
            private final Button button = cellButton(text, tooltip);

            {
                button.setOnAction(event -> action.accept(getItem()));
            }

            @Override
            protected void updateItem(T item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    return;
                }
                button.setDisable(disabled.test(item));
                setGraphic(button);
            }
        });
    }

    static Button cellButton(String text, String tooltip) {
        Button button = new Button(text);
        button.getStyleClass().add("cell-button");
        button.setTooltip(new Tooltip(tooltip));
        return button;
    }

    /** Shows the order status as a coloured label (style classes status-new, status-paid, ...). */
    static <T> void orderStatus(TableColumn<T, OrderStatus> column, Function<T, OrderStatus> status) {
        statusPill(column, status, Labels::orderStatus);
    }

    /** Shows the delivery status as a coloured label (style classes status-ordered, status-received). */
    static <T> void deliveryStatus(TableColumn<T, DeliveryStatus> column, Function<T, DeliveryStatus> status) {
        statusPill(column, status, Labels::deliveryStatus);
    }

    private static <T, S extends Enum<S>> void statusPill(TableColumn<T, S> column, Function<T, S> status,
                                                          Function<S, String> text) {
        column.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(status.apply(cell.getValue())));
        column.setCellFactory(c -> new TableCell<>() {
            private final Label label = new Label();

            @Override
            protected void updateItem(S value, boolean empty) {
                super.updateItem(value, empty);
                if (empty || value == null) {
                    setGraphic(null);
                    return;
                }
                label.setText(text.apply(value));
                label.getStyleClass().setAll("label", "status-pill", "status-" + value.name().toLowerCase(Locale.ROOT));
                setGraphic(label);
            }
        });
    }

    private static final class FieldCell extends TableCell<Product, Product> {

        private final Map<Long, String> typed;
        private final Predicate<Product> disabled;
        private final TextField field = new TextField();
        private Product product;

        FieldCell(Map<Long, String> typed, String prompt, Consumer<Product> onEnter, Predicate<Product> disabled) {
            this.typed = typed;
            this.disabled = disabled;
            field.setPromptText(prompt);
            field.getStyleClass().add("cell-field");
            field.textProperty().addListener((observable, previous, text) -> {
                if (product == null) {
                    return;
                }
                if (text.isBlank()) {
                    typed.remove(product.id());
                } else {
                    typed.put(product.id(), text);
                }
            });
            field.setOnAction(event -> {
                if (product != null && !disabled.test(product)) {
                    onEnter.accept(product);
                }
            });
        }

        @Override
        protected void updateItem(Product item, boolean empty) {
            super.updateItem(item, empty);
            product = null; // the text set below belongs to the new row
            if (empty || item == null) {
                setGraphic(null);
                return;
            }
            String text = typed.getOrDefault(item.id(), "");
            if (!field.getText().equals(text)) {
                field.setText(text);
            }
            field.setDisable(disabled.test(item));
            product = item;
            setGraphic(field);
        }
    }
}
