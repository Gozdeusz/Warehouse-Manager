package pl.warehousemanager.ui;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pl.warehousemanager.model.Order;
import pl.warehousemanager.model.OrderItem;
import pl.warehousemanager.model.OrderStatus;
import pl.warehousemanager.service.OrderService;
import pl.warehousemanager.service.Phones;
import pl.warehousemanager.service.ProductService;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Order list with the status actions of the selected order. Only actions allowed in its status are enabled.
 * While the view is open the list refreshes itself, which also ends overdue reservations. New orders are composed
 * in a window of their own. The search narrows the loaded list with every typed letter (E-37). The selected order is
 * shown on two cards, the customer and the items, in an area that scrolls when they are longer (E-38). An opened list
 * starts with its newest orders, the others follow a moment later (E-43).
 */
public class OrderListController {

    private static final Logger log = LoggerFactory.getLogger(OrderListController.class);
    private static final PseudoClass ERROR = PseudoClass.getPseudoClass("error");
    private static final Duration REFRESH_INTERVAL = Duration.seconds(30);
    private static final double ORDER_WINDOW_WIDTH = 1100;
    private static final double ORDER_WINDOW_HEIGHT = 720;

    @FXML
    private Parent root;
    @FXML
    private TextField searchField;
    @FXML
    private ComboBox<OrderStatus> statusFilter;
    @FXML
    private TableView<Order> table;
    @FXML
    private TableColumn<Order, String> numberColumn;
    @FXML
    private TableColumn<Order, String> createdColumn;
    @FXML
    private TableColumn<Order, String> customerColumn;
    @FXML
    private TableColumn<Order, String> phoneColumn;
    @FXML
    private TableColumn<Order, String> deliveryColumn;
    @FXML
    private TableColumn<Order, OrderStatus> statusColumn;
    @FXML
    private TableColumn<Order, BigDecimal> totalColumn;
    @FXML
    private TableColumn<Order, String> reservedColumn;
    @FXML
    private TableColumn<Order, String> createdByColumn;
    @FXML
    private VBox customerBox;
    @FXML
    private Label itemsTitleLabel;
    @FXML
    private Label datesLabel;
    @FXML
    private TableView<OrderItem> itemsTable;
    @FXML
    private TableColumn<OrderItem, String> itemSkuColumn;
    @FXML
    private TableColumn<OrderItem, String> itemNameColumn;
    @FXML
    private TableColumn<OrderItem, Integer> itemQuantityColumn;
    @FXML
    private TableColumn<OrderItem, BigDecimal> itemPriceColumn;
    @FXML
    private TableColumn<OrderItem, BigDecimal> itemValueColumn;
    @FXML
    private Label itemsTotalLabel;
    @FXML
    private HBox actionsBox;
    @FXML
    private Button payButton;
    @FXML
    private Button shipButton;
    @FXML
    private Button completeButton;
    @FXML
    private Button cancelButton;
    @FXML
    private Label statusLabel;

    private final OrderService orderService;
    private final ProductService productService;
    private final Navigator navigator;
    private final ObservableList<Order> orders = FXCollections.observableArrayList();
    private final FilteredList<Order> shownOrders = new FilteredList<>(orders);
    private final ListLoader loader = new ListLoader();
    private final Timeline autoRefresh = new Timeline(new KeyFrame(REFRESH_INTERVAL, event -> refreshAutomatically()));
    private boolean replacingRows;
    private Long itemsOrderId;
    private Long orderToSelect;
    private OrderStatus startStatus;

    public OrderListController(OrderService orderService, ProductService productService, Navigator navigator) {
        this.orderService = orderService;
        this.productService = productService;
        this.navigator = navigator;
    }

    /** Opens the list with only the orders in this status, e.g. from a tile of the main panel. */
    void showStatus(OrderStatus status) {
        startStatus = status;
    }

    @FXML
    private void initialize() {
        Tables.column(numberColumn, Order::number);
        Tables.column(createdColumn, order -> Labels.dateTime(order.createdAt()));
        Tables.column(customerColumn, Order::customerName);
        Tables.column(phoneColumn, Order::customerPhone);
        Tables.column(deliveryColumn, order -> Labels.deliveryType(order.deliveryType()));
        Tables.orderStatus(statusColumn, Order::status);
        Tables.number(totalColumn, Order::totalAmount, Labels::money);
        Tables.column(reservedColumn,
                order -> order.status() == OrderStatus.NEW ? Labels.dateTime(order.reservedUntil()) : "");
        Tables.column(createdByColumn, Order::createdByName);
        Tables.column(itemSkuColumn, OrderItem::sku);
        Tables.column(itemNameColumn, OrderItem::productName);
        Tables.number(itemQuantityColumn, OrderItem::quantity, String::valueOf);
        Tables.number(itemPriceColumn, OrderItem::unitPrice, Labels::money);
        Tables.number(itemValueColumn, OrderItem::value, Labels::money);
        Details.fitToRows(itemsTable);
        datesLabel.managedProperty().bind(datesLabel.visibleProperty());
        itemsTotalLabel.managedProperty().bind(itemsTotalLabel.visibleProperty());

        Labels.filter(statusFilter, Labels::orderStatus);
        Labels.filterItems(statusFilter, List.of(OrderStatus.values()));
        statusFilter.setValue(startStatus);
        statusFilter.valueProperty().addListener((observable, previous, status) -> open());
        Tables.rows(table, shownOrders);
        searchField.textProperty().addListener((observable, previous, text) -> shownOrders.setPredicate(matching(text)));
        table.getSelectionModel().selectedItemProperty().addListener((observable, previous, order) -> {
            if (!replacingRows) {
                showDetails(order);
            }
        });
        showDetails(null);
        open();
        autoRefresh.setCycleCount(Animation.INDEFINITE);
        autoRefresh.play();
    }

    /**
     * Shows the newest orders at once and the others a moment later. A sorted or searched list is shown only whole, as
     * other orders may come first in it, and so is a list with a selected order, which could be missing for a moment.
     */
    private void open() {
        OrderStatus status = statusFilter.getValue();
        if (Tables.inLoadedOrder(table, searchField) && table.getSelectionModel().isEmpty()) {
            loader.loadInStages(limit -> orderService.findNewest(status, limit), this::showOrders);
        } else {
            refresh();
        }
    }

    /** Reloads the list and keeps the selected order selected. */
    void refresh() {
        OrderStatus status = statusFilter.getValue();
        loader.load(() -> orderService.find(status), this::showOrders);
    }

    @FXML
    private void onRefresh() {
        refresh();
    }

    @FXML
    private void onAddOrder() {
        NewOrderController form = new NewOrderController(orderService, productService);
        form.showAndWait(navigator.modalWindow(View.NEW_ORDER, form, ORDER_WINDOW_WIDTH, ORDER_WINDOW_HEIGHT));
        if (form.closingMessage() != null) {
            statusLabel.pseudoClassStateChanged(ERROR, false);
            statusLabel.setText(form.closingMessage());
        }
        orderToSelect = form.savedOrderId();
        if (orderToSelect != null) {
            searchField.clear(); // the saved order is shown whatever was searched for
        }
        OrderStatus filter = statusFilter.getValue();
        if (orderToSelect != null && filter != null && filter != OrderStatus.NEW) {
            statusFilter.setValue(null); // the saved order awaits payment; the listener reloads the list
        } else {
            refresh();
        }
    }

    @FXML
    private void onShowAll() {
        searchField.clear();
        statusFilter.setValue(null);
    }

    @FXML
    private void onPay() {
        runAction(orderService::pay, "Opłacono zamówienie %s.", "Zamówienie %s było już opłacone.");
    }

    @FXML
    private void onShip() {
        runAction(orderService::markShipped, "Zamówienie %s oznaczono jako wysłane.",
                "Zamówienie %s było już wysłane.");
    }

    @FXML
    private void onComplete() {
        runAction(orderService::markCompleted, "Zamówienie %s oznaczono jako zrealizowane.",
                "Zamówienie %s było już zrealizowane.");
    }

    @FXML
    private void onCancel() {
        Order order = table.getSelectionModel().getSelectedItem();
        String stockNote = order != null && order.status() == OrderStatus.PAID ? " Towar wróci na stan magazynu." : "";
        if (order != null && Dialogs.confirm("Anulować zamówienie " + order.number() + "?" + stockNote)) {
            runAction(orderService::cancel, "Anulowano zamówienie %s.", "Zamówienie %s było już anulowane.");
        }
    }

    private void runAction(OrderAction action, String doneMessage, String unchangedMessage) {
        Order order = table.getSelectionModel().getSelectedItem();
        if (order == null) {
            return;
        }
        UiTasks.run(() -> action.apply(order.id()), changed -> {
            statusLabel.pseudoClassStateChanged(ERROR, false);
            statusLabel.setText(String.format(changed ? doneMessage : unchangedMessage, order.number()));
            refresh();
        }, error -> {
            Dialogs.showError(error);
            refresh();
        }, actionsBox);
    }

    private void refreshAutomatically() {
        if (root.getScene() == null) {
            autoRefresh.stop(); // the view was closed: another module was opened or the user logged out
            return;
        }
        OrderStatus status = statusFilter.getValue();
        loader.load(() -> orderService.find(status), this::showOrders, error -> {
            log.warn("Automatic refresh of the order list failed", error);
            statusLabel.pseudoClassStateChanged(ERROR, true);
            statusLabel.setText("Nie udało się odświeżyć listy zamówień. Spróbuj przyciskiem „Odśwież”.");
        });
    }

    /** Keeps the selected order selected; an order just saved in the order window is selected instead. */
    private void showOrders(List<Order> loaded) {
        Order selected = table.getSelectionModel().getSelectedItem();
        replacingRows = true;
        orders.setAll(loaded);
        Optional<Order> saved = byId(shownOrders, orderToSelect);
        if (saved.isPresent()) {
            orderToSelect = null;
            table.getSelectionModel().select(saved.get());
            table.scrollTo(saved.get());
        } else if (selected != null) {
            byId(shownOrders, selected.id()).ifPresent(order -> table.getSelectionModel().select(order));
        }
        replacingRows = false;
        showDetails(table.getSelectionModel().getSelectedItem());
    }

    private void showDetails(Order order) {
        payButton.setDisable(order == null || !order.canChangeTo(OrderStatus.PAID));
        shipButton.setDisable(order == null || !order.canChangeTo(OrderStatus.SHIPPED));
        completeButton.setDisable(order == null || !order.canChangeTo(OrderStatus.COMPLETED));
        cancelButton.setDisable(order == null || !order.canChangeTo(OrderStatus.CANCELLED));
        if (order == null) {
            itemsOrderId = null;
            itemsTable.getItems().clear();
            customerBox.getChildren().setAll(Details.hint("Wybierz zamówienie z listy."));
            itemsTitleLabel.setText("Pozycje zamówienia");
            datesLabel.setVisible(false);
            itemsTotalLabel.setVisible(false);
            return;
        }
        customerBox.getChildren().setAll(customerDetails(order));
        itemsTitleLabel.setText("Pozycje zamówienia " + order.number());
        datesLabel.setText(dates(order));
        datesLabel.setVisible(!datesLabel.getText().isEmpty());
        itemsTotalLabel.setText("Razem: " + Labels.money(order.totalAmount()) + " zł");
        itemsTotalLabel.setVisible(true);
        if (!Objects.equals(itemsOrderId, order.id())) {
            long orderId = order.id();
            itemsOrderId = orderId;
            itemsTable.getItems().clear();
            UiTasks.run(() -> orderService.findItems(orderId), items -> {
                if (Objects.equals(itemsOrderId, orderId)) {
                    Tables.replaceRows(itemsTable, items);
                }
            });
        }
    }

    /** Number or customer's name containing the text, or a phone that starts with its digits typed without the prefix. */
    private static Predicate<Order> matching(String text) {
        String query = text == null ? "" : text.strip().toLowerCase(Locale.ROOT);
        String digits = query.matches("[0-9 ()+-]+") ? Phones.withoutPrefix(query) : "";
        return order -> order.number().toLowerCase(Locale.ROOT).contains(query)
                || order.customerName().toLowerCase(Locale.ROOT).contains(query)
                || !digits.isEmpty() && Phones.withoutPrefix(order.customerPhone()).startsWith(digits);
    }

    private static Optional<Order> byId(List<Order> orders, Long id) {
        return orders.stream().filter(order -> id != null && order.id() == id).findFirst();
    }

    private static List<Node> customerDetails(Order order) {
        List<Node> rows = new ArrayList<>(List.of(
                Details.row("Klient", order.customerName()),
                Details.row("Telefon", order.customerPhone()),
                Details.row("Realizacja", Labels.deliveryType(order.deliveryType()))));
        if (order.shippingAddress() != null) {
            rows.add(Details.row("Adres", order.shippingAddress()));
        }
        return rows;
    }

    private static String dates(Order order) {
        List<String> dates = new ArrayList<>();
        if (order.paidAt() != null) {
            dates.add("Opłacone: " + Labels.dateTime(order.paidAt()));
        }
        if (order.completedAt() != null) {
            dates.add("Zrealizowane: " + Labels.dateTime(order.completedAt()));
        }
        return String.join("   ·   ", dates);
    }

    @FunctionalInterface
    private interface OrderAction {
        boolean apply(long orderId);
    }
}
