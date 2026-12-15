package pl.warehousemanager.ui;

import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.VBox;
import pl.warehousemanager.model.Delivery;
import pl.warehousemanager.model.DeliveryFilter;
import pl.warehousemanager.model.DeliveryItem;
import pl.warehousemanager.model.DeliveryStatus;
import pl.warehousemanager.model.Supplier;
import pl.warehousemanager.service.DeliveryService;
import pl.warehousemanager.service.ProductService;
import pl.warehousemanager.service.SupplierService;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Deliveries (E-39, E-40), those waiting for receipt first, filtered by supplier and dates as soon as a filter changes.
 * The supplier and the items of the selected delivery are shown on two cards under the list. Goods are ordered from a
 * supplier in a window of their own, and a waiting delivery is received in another one, after counting what arrived.
 */
public class DeliveriesController {

    private static final PseudoClass SHORTAGE = PseudoClass.getPseudoClass("shortage");
    private static final double ORDER_WINDOW_WIDTH = 960;
    private static final double ORDER_WINDOW_HEIGHT = 720;
    private static final double RECEIPT_WINDOW_WIDTH = 860;
    private static final double RECEIPT_WINDOW_HEIGHT = 600;

    @FXML
    private Parent root;
    @FXML
    private Button receiveButton;
    @FXML
    private ComboBox<Supplier> supplierFilter;
    @FXML
    private DatePicker fromPicker;
    @FXML
    private DatePicker toPicker;
    @FXML
    private TableView<Delivery> table;
    @FXML
    private TableColumn<Delivery, String> numberColumn;
    @FXML
    private TableColumn<Delivery, DeliveryStatus> statusColumn;
    @FXML
    private TableColumn<Delivery, String> supplierColumn;
    @FXML
    private TableColumn<Delivery, String> orderedColumn;
    @FXML
    private TableColumn<Delivery, String> receivedColumn;
    @FXML
    private TableColumn<Delivery, Integer> itemCountColumn;
    @FXML
    private TableColumn<Delivery, BigDecimal> valueColumn;
    @FXML
    private VBox supplierBox;
    @FXML
    private Label itemsTitleLabel;
    @FXML
    private Label itemsTotalLabel;
    @FXML
    private Label datesLabel;
    @FXML
    private TableView<DeliveryItem> itemsTable;
    @FXML
    private TableColumn<DeliveryItem, String> itemSkuColumn;
    @FXML
    private TableColumn<DeliveryItem, String> itemNameColumn;
    @FXML
    private TableColumn<DeliveryItem, DeliveryItem> itemQuantityColumn;
    @FXML
    private TableColumn<DeliveryItem, BigDecimal> itemPriceColumn;
    @FXML
    private TableColumn<DeliveryItem, BigDecimal> itemValueColumn;
    @FXML
    private Label statusLabel;

    private final DeliveryService deliveryService;
    private final SupplierService supplierService;
    private final ProductService productService;
    private final Navigator navigator;
    private final ObservableList<Delivery> deliveries = FXCollections.observableArrayList();
    private final ListLoader loader = new ListLoader();
    private boolean clearingFilters;
    private boolean replacingRows;
    private Delivery itemsDelivery;
    private String deliveryToSelect;

    public DeliveriesController(DeliveryService deliveryService, SupplierService supplierService,
                                ProductService productService, Navigator navigator) {
        this.deliveryService = deliveryService;
        this.supplierService = supplierService;
        this.productService = productService;
        this.navigator = navigator;
    }

    @FXML
    private void initialize() {
        Tables.column(numberColumn, Delivery::number);
        Tables.deliveryStatus(statusColumn, Delivery::status);
        Tables.column(supplierColumn, delivery -> delivery.supplier().name());
        Tables.column(orderedColumn, delivery -> Labels.date(delivery.orderedAt()));
        Tables.column(receivedColumn,
                delivery -> delivery.receivedAt() == null ? "—" : Labels.date(delivery.receivedAt()));
        Tables.number(itemCountColumn, Delivery::itemCount, String::valueOf);
        Tables.number(valueColumn, Delivery::value, DeliveriesController::price);
        Tables.rows(table, deliveries);
        Tables.column(itemSkuColumn, DeliveryItem::sku);
        Tables.column(itemNameColumn, DeliveryItem::productName);
        itemQuantityColumn.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue()));
        itemQuantityColumn.setCellFactory(column -> new QuantityCell());
        itemQuantityColumn.setComparator(Comparator.comparingInt(DeliveryItem::quantity));
        Tables.number(itemPriceColumn, DeliveryItem::unitPurchasePrice, DeliveriesController::price);
        Tables.number(itemValueColumn, DeliveryItem::value, DeliveriesController::price);
        Details.fitToRows(itemsTable);
        datesLabel.managedProperty().bind(datesLabel.visibleProperty());
        itemsTotalLabel.managedProperty().bind(itemsTotalLabel.visibleProperty());
        receiveButton.disableProperty().bind(Bindings.createBooleanBinding(() -> {
            Delivery selected = table.getSelectionModel().getSelectedItem();
            return selected == null || !selected.awaitsReceipt();
        }, table.getSelectionModel().selectedItemProperty()));

        Labels.filter(supplierFilter, Supplier::name);
        supplierFilter.valueProperty().addListener((observable, previous, supplier) -> filtersChanged());
        fromPicker.valueProperty().addListener((observable, previous, date) -> filtersChanged());
        toPicker.valueProperty().addListener((observable, previous, date) -> filtersChanged());
        table.getSelectionModel().selectedItemProperty().addListener((observable, previous, delivery) -> {
            if (!replacingRows) {
                showDetails(delivery);
            }
        });
        showDetails(null);
        loadSuppliers();
        refresh();
    }

    @FXML
    private void onOrder() {
        NewDeliveryController form = new NewDeliveryController(deliveryService, supplierService, productService);
        form.showAndWait(navigator.modalWindow(View.NEW_DELIVERY, form, ORDER_WINDOW_WIDTH, ORDER_WINDOW_HEIGHT));
        if (form.orderedNumber() != null) {
            loadSuppliers(); // the supplier may appear on the list for the first time
            show(form.orderedNumber(), "Zamówiono dostawę " + form.orderedNumber()
                    + ". Gdy towar dotrze, zaznacz ją i kliknij „Przyjmij dostawę”.");
        }
    }

    @FXML
    private void onReceive() {
        Delivery delivery = table.getSelectionModel().getSelectedItem();
        if (delivery == null || !delivery.awaitsReceipt()) {
            return;
        }
        ReceiveDeliveryController form = new ReceiveDeliveryController(deliveryService, delivery);
        form.showAndWait(navigator.modalWindow(View.RECEIVE_DELIVERY, form, RECEIPT_WINDOW_WIDTH,
                RECEIPT_WINDOW_HEIGHT));
        if (form.receivedNumber() != null) {
            show(form.receivedNumber(), "Przyjęto dostawę " + form.receivedNumber() + ".");
        } else {
            refresh(); // someone else may have received it meanwhile
        }
    }

    /** Selects the delivery after the list is read again, whatever the filters were. */
    private void show(String number, String message) {
        statusLabel.setText(message);
        deliveryToSelect = number;
        clearFilters();
    }

    @FXML
    private void onClearFilters() {
        clearFilters();
    }

    private void clearFilters() {
        clearingFilters = true;
        supplierFilter.setValue(null);
        fromPicker.setValue(null);
        toPicker.setValue(null);
        clearingFilters = false;
        refresh();
    }

    private void filtersChanged() {
        if (!clearingFilters) {
            refresh();
        }
    }

    private void loadSuppliers() {
        UiTasks.run(deliveryService::findSuppliers, suppliers -> Labels.filterItems(supplierFilter, suppliers));
    }

    private void refresh() {
        Supplier supplier = supplierFilter.getValue();
        DeliveryFilter filter = new DeliveryFilter(supplier == null ? null : supplier.id(), fromPicker.getValue(),
                toPicker.getValue());
        loader.load(() -> deliveryService.find(filter), this::showDeliveries);
    }

    /** Keeps the selected delivery selected; a delivery just ordered or received is selected instead. */
    private void showDeliveries(List<Delivery> loaded) {
        Delivery selected = table.getSelectionModel().getSelectedItem();
        replacingRows = true;
        deliveries.setAll(loaded);
        Optional<Delivery> changed = find(loaded, delivery -> delivery.number().equals(deliveryToSelect));
        if (changed.isPresent()) {
            deliveryToSelect = null;
            table.getSelectionModel().select(changed.get());
            table.scrollTo(changed.get());
        } else if (selected != null) {
            find(loaded, delivery -> delivery.id() == selected.id())
                    .ifPresent(delivery -> table.getSelectionModel().select(delivery));
        }
        replacingRows = false;
        showDetails(table.getSelectionModel().getSelectedItem());
    }

    private void showDetails(Delivery delivery) {
        if (delivery == null) {
            itemsDelivery = null;
            itemsTable.getItems().clear();
            supplierBox.getChildren().setAll(Details.hint("Wybierz dostawę z listy."));
            itemsTitleLabel.setText("Pozycje dostawy");
            datesLabel.setVisible(false);
            itemsTotalLabel.setVisible(false);
            return;
        }
        supplierBox.getChildren().setAll(supplierDetails(delivery.supplier()));
        itemsTitleLabel.setText("Pozycje dostawy " + delivery.number());
        datesLabel.setText("Zamówiono: " + Labels.dateTime(delivery.orderedAt()) + " (" + delivery.orderedByName()
                + ")\n" + (delivery.awaitsReceipt()
                ? "Oczekuje na przyjęcie: gdy towar dotrze, kliknij „Przyjmij dostawę”."
                : "Przyjęto: " + Labels.dateTime(delivery.receivedAt()) + " (" + delivery.receivedByName() + ")"));
        datesLabel.setVisible(true);
        itemsTotalLabel.setText("Razem: " + Labels.money(delivery.value()) + " zł");
        itemsTotalLabel.setVisible(delivery.value() != null);
        if (!delivery.equals(itemsDelivery)) { // read again once the delivery is received
            itemsDelivery = delivery;
            itemsTable.getItems().clear();
            UiTasks.run(() -> deliveryService.findItems(delivery.id()), items -> {
                if (delivery.equals(itemsDelivery)) {
                    Tables.replaceRows(itemsTable, items);
                }
            });
        }
    }

    private static List<Node> supplierDetails(Supplier supplier) {
        List<Node> rows = new ArrayList<>(List.of(Details.row("Nazwa", supplier.name())));
        if (supplier.phone() != null) {
            rows.add(Details.row("Telefon", supplier.phone()));
        }
        if (supplier.email() != null) {
            rows.add(Details.row("E-mail", supplier.email()));
        }
        if (supplier.address() != null) {
            rows.add(Details.row("Adres", supplier.address()));
        }
        return rows;
    }

    /** The ordered quantity, or the received one; "10 z 12" in red when goods were missing. */
    private static final class QuantityCell extends TableCell<DeliveryItem, DeliveryItem> {

        @Override
        protected void updateItem(DeliveryItem item, boolean empty) {
            super.updateItem(item, empty);
            boolean shortage = !empty && item != null && item.missing() > 0;
            setText(empty || item == null ? null
                    : shortage ? item.receivedQuantity() + " z " + item.orderedQuantity()
                    : String.valueOf(item.orderedQuantity()));
            pseudoClassStateChanged(SHORTAGE, shortage);
        }
    }

    /** A purchase price is optional, so a value may be unknown. */
    private static String price(BigDecimal value) {
        return value == null ? "—" : Labels.money(value);
    }

    private static Optional<Delivery> find(List<Delivery> deliveries, Predicate<Delivery> condition) {
        return deliveries.stream().filter(condition).findFirst();
    }
}
