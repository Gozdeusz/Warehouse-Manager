package pl.warehousemanager.ui;

import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.event.Event;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.stage.Stage;
import pl.warehousemanager.model.Delivery;
import pl.warehousemanager.model.DeliveryItem;
import pl.warehousemanager.model.ReceivedQuantity;
import pl.warehousemanager.service.DeliveryService;

import java.util.List;

/**
 * Receiving a delivery ordered earlier (E-40): the received quantity of each item is counted and typed in, 0 at first,
 * and "Zgadza się" puts the ordered quantity. A delivery with missing goods is received too, so that the stock matches
 * what arrived. The window closes only with "Anuluj" or once the delivery is received.
 */
public class ReceiveDeliveryController {

    private static final double MIN_WIDTH = 760;
    private static final double MIN_HEIGHT = 480;

    @FXML
    private Parent root;
    @FXML
    private Label titleLabel;
    @FXML
    private Label orderLabel;
    @FXML
    private TableView<Row> itemsTable;
    @FXML
    private Label placeholderLabel;
    @FXML
    private TableColumn<Row, String> skuColumn;
    @FXML
    private TableColumn<Row, String> productColumn;
    @FXML
    private TableColumn<Row, String> orderedColumn;
    @FXML
    private TableColumn<Row, Row> receivedColumn;
    @FXML
    private TableColumn<Row, Row> matchesColumn;
    @FXML
    private Label summaryLabel;
    @FXML
    private Button confirmButton;

    private final DeliveryService deliveryService;
    private final Delivery delivery;
    private Stage window;
    private String receivedNumber;

    public ReceiveDeliveryController(DeliveryService deliveryService, Delivery delivery) {
        this.deliveryService = deliveryService;
        this.delivery = delivery;
    }

    @FXML
    private void initialize() {
        titleLabel.setText("Przyjęcie dostawy " + delivery.number());
        orderLabel.setText("Dostawca: " + delivery.supplier().name() + "   ·   Zamówiono: "
                + Labels.dateTime(delivery.orderedAt()) + " (" + delivery.orderedByName() + ")");
        Tables.column(skuColumn, row -> row.item.sku());
        Tables.column(productColumn, row -> row.item.productName());
        Tables.column(orderedColumn, row -> String.valueOf(row.item.orderedQuantity()));
        receivedColumn.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue()));
        receivedColumn.setCellFactory(column -> new QuantityCell());
        matchesColumn.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue()));
        matchesColumn.setCellFactory(column -> new MatchesCell());
        confirmButton.disableProperty().bind(Bindings.isEmpty(itemsTable.getItems()));
        placeholderLabel.setText("Wczytywanie pozycji…");
        UiTasks.run(() -> deliveryService.findItems(delivery.id()), this::showItems, error -> {
            placeholderLabel.setText("Nie udało się wczytać pozycji dostawy.");
            Dialogs.showError(error);
        }, root);
    }

    /** Shows the window and returns once it is closed. */
    void showAndWait(Stage window) {
        this.window = window;
        window.setMinWidth(MIN_WIDTH);
        window.setMinHeight(MIN_HEIGHT);
        window.setOnCloseRequest(Event::consume); // only "Anuluj" or the receipt closes the window
        window.showAndWait();
    }

    /** The number of the delivery received in the window, for the list; null when it was not received. */
    String receivedNumber() {
        return receivedNumber;
    }

    @FXML
    private void onConfirm() {
        List<Row> rows = itemsTable.getItems();
        if (rows.stream().allMatch(row -> row.quantity() == 0)) {
            Dialogs.showWarning("Nie wpisano żadnej przyjętej ilości. Policz towar i wpisz, ile sztuk przyjęto.");
            return;
        }
        int missing = rows.stream().mapToInt(Row::missing).sum();
        long shortItems = rows.stream().filter(row -> row.missing() > 0).count();
        if (missing > 0 && !Dialogs.confirm("Brakuje " + missing + " szt. w " + (shortItems == 1 ? "1 pozycji"
                : shortItems + " pozycjach") + ". Stany wzrosną tylko o przyjęte ilości, a braki zostaną zapisane "
                + "przy dostawie. Potwierdzić dostawę?")) {
            return;
        }
        List<ReceivedQuantity> counted = rows.stream().map(Row::counted).toList();
        UiTasks.run(() -> deliveryService.receive(delivery.id(), counted), number -> {
            receivedNumber = number;
            window.close();
        }, Dialogs::showError, root);
    }

    @FXML
    private void onCancel() {
        if (itemsTable.getItems().stream().allMatch(row -> row.quantity() == 0)
                || Dialogs.confirm("Zamknąć bez przyjęcia dostawy? Wpisane ilości nie zostaną zapisane.")) {
            window.close();
        }
    }

    private void showItems(List<DeliveryItem> items) {
        itemsTable.getItems().setAll(items.stream().map(Row::new).toList());
        itemsTable.getItems().forEach(row -> row.received.addListener((observable, previous, text) -> showSummary()));
        placeholderLabel.setText("Ta dostawa nie ma pozycji.");
        showSummary();
    }

    private void showSummary() {
        int ordered = itemsTable.getItems().stream().mapToInt(row -> row.item.orderedQuantity()).sum();
        int received = itemsTable.getItems().stream().mapToInt(Row::quantity).sum();
        summaryLabel.setText("Przyjęto " + received + " z " + ordered + " szt.");
    }

    /** One item being counted: the typed quantity, 0 at first, and whether it matches the order. */
    static final class Row {

        private final DeliveryItem item;
        private final StringProperty received = new SimpleStringProperty("0");
        private final BooleanProperty matches = new SimpleBooleanProperty();

        Row(DeliveryItem item) {
            this.item = item;
            received.addListener((observable, previous, text) -> matches.set(quantity() == item.orderedQuantity()));
            matches.addListener((observable, previous, ticked) -> {
                if (ticked) {
                    received.set(String.valueOf(item.orderedQuantity()));
                } else if (quantity() == item.orderedQuantity()) {
                    received.set("0");
                }
            });
        }

        /** An empty field counts as 0. */
        int quantity() {
            String text = received.get();
            return text == null || text.isEmpty() ? 0 : Integer.parseInt(text);
        }

        int missing() {
            return item.orderedQuantity() - quantity();
        }

        ReceivedQuantity counted() {
            return new ReceivedQuantity(item.productId(), quantity());
        }
    }

    /** The received quantity: digits only, at most the ordered quantity; typing replaces the 0. */
    private static final class QuantityCell extends TableCell<Row, Row> {

        private final TextField field = new TextField();
        private Row row;

        QuantityCell() {
            field.getStyleClass().add("cell-field");
            field.setAlignment(Pos.CENTER_RIGHT);
            field.setPrefColumnCount(5);
            field.setTextFormatter(new TextFormatter<String>(change ->
                    accepts(change.getControlNewText()) ? change : null));
            field.focusedProperty().addListener((observable, previous, focused) -> {
                if (focused) {
                    Platform.runLater(field::selectAll);
                } else if (field.getText().isEmpty()) {
                    field.setText("0");
                }
            });
        }

        private boolean accepts(String text) {
            return row == null || text.isEmpty()
                    || text.matches("\\d{1,6}") && Integer.parseInt(text) <= row.item.orderedQuantity();
        }

        @Override
        protected void updateItem(Row item, boolean empty) {
            super.updateItem(item, empty);
            if (row != null) {
                field.textProperty().unbindBidirectional(row.received);
            }
            row = empty ? null : item;
            if (row == null) {
                setGraphic(null);
                return;
            }
            field.textProperty().bindBidirectional(row.received);
            setGraphic(field);
        }
    }

    /** "Zgadza się": ticked puts the ordered quantity into the field, unticked puts 0 back. */
    private static final class MatchesCell extends TableCell<Row, Row> {

        private final CheckBox box = new CheckBox();
        private Row row;

        @Override
        protected void updateItem(Row item, boolean empty) {
            super.updateItem(item, empty);
            if (row != null) {
                box.selectedProperty().unbindBidirectional(row.matches);
            }
            row = empty ? null : item;
            if (row == null) {
                setGraphic(null);
                return;
            }
            box.selectedProperty().bindBidirectional(row.matches);
            setGraphic(box);
        }
    }
}
