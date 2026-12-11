package pl.warehousemanager.ui;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.util.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pl.warehousemanager.model.Order;
import pl.warehousemanager.model.OrderItem;
import pl.warehousemanager.model.OrderStatus;
import pl.warehousemanager.service.OrderService;

import java.util.List;
import java.util.Objects;

/**
 * Order list with the status actions of the selected order. Only actions allowed in its status are enabled.
 * While the view is open the list refreshes itself, which also ends overdue reservations.
 */
public class OrderListController {

    private static final Logger log = LoggerFactory.getLogger(OrderListController.class);
    private static final PseudoClass ERROR = PseudoClass.getPseudoClass("error");
    private static final Duration REFRESH_INTERVAL = Duration.seconds(30);

    @FXML
    private Parent root;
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
    private TableColumn<Order, String> totalColumn;
    @FXML
    private TableColumn<Order, String> reservedColumn;
    @FXML
    private TableColumn<Order, String> createdByColumn;
    @FXML
    private Label detailsLabel;
    @FXML
    private TableView<OrderItem> itemsTable;
    @FXML
    private TableColumn<OrderItem, String> itemSkuColumn;
    @FXML
    private TableColumn<OrderItem, String> itemNameColumn;
    @FXML
    private TableColumn<OrderItem, String> itemQuantityColumn;
    @FXML
    private TableColumn<OrderItem, String> itemPriceColumn;
    @FXML
    private TableColumn<OrderItem, String> itemValueColumn;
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
    private final Timeline autoRefresh = new Timeline(new KeyFrame(REFRESH_INTERVAL, event -> refreshAutomatically()));
    private boolean replacingRows;
    private Long itemsOrderId;

    public OrderListController(OrderService orderService) {
        this.orderService = orderService;
    }

    @FXML
    private void initialize() {
        Tables.column(numberColumn, Order::number);
        Tables.column(createdColumn, order -> Labels.dateTime(order.createdAt()));
        Tables.column(customerColumn, Order::customerName);
        Tables.column(phoneColumn, Order::customerPhone);
        Tables.column(deliveryColumn, order -> Labels.deliveryType(order.deliveryType()));
        Tables.orderStatus(statusColumn, Order::status);
        Tables.column(totalColumn, order -> Labels.money(order.totalAmount()));
        Tables.column(reservedColumn,
                order -> order.status() == OrderStatus.NEW ? Labels.dateTime(order.reservedUntil()) : "");
        Tables.column(createdByColumn, Order::createdByName);
        Tables.column(itemSkuColumn, OrderItem::sku);
        Tables.column(itemNameColumn, OrderItem::productName);
        Tables.column(itemQuantityColumn, item -> String.valueOf(item.quantity()));
        Tables.column(itemPriceColumn, item -> Labels.money(item.unitPrice()));
        Tables.column(itemValueColumn, item -> Labels.money(item.value()));

        statusFilter.getItems().setAll(OrderStatus.values());
        statusFilter.setConverter(Labels.converter(Labels::orderStatus));
        statusFilter.valueProperty().addListener((observable, previous, status) -> refresh());
        table.getSelectionModel().selectedItemProperty().addListener((observable, previous, order) -> {
            if (!replacingRows) {
                showDetails(order);
            }
        });
        showDetails(null);
        refresh();
        autoRefresh.setCycleCount(Animation.INDEFINITE);
        autoRefresh.play();
    }

    /** Reloads the list and keeps the selected order selected. */
    void refresh() {
        UiTasks.run(() -> orderService.find(statusFilter.getValue()), this::showOrders);
    }

    @FXML
    private void onRefresh() {
        refresh();
    }

    @FXML
    private void onShowAll() {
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
        UiTasks.run(() -> orderService.find(statusFilter.getValue()), this::showOrders, error -> {
            log.warn("Automatic refresh of the order list failed", error);
            statusLabel.pseudoClassStateChanged(ERROR, true);
            statusLabel.setText("Nie udało się odświeżyć listy zamówień. Spróbuj przyciskiem „Odśwież”.");
        });
    }

    private void showOrders(List<Order> orders) {
        Order selected = table.getSelectionModel().getSelectedItem();
        replacingRows = true;
        table.getItems().setAll(orders);
        if (selected != null) {
            orders.stream()
                    .filter(order -> order.id() == selected.id())
                    .findFirst()
                    .ifPresent(order -> table.getSelectionModel().select(order));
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
            detailsLabel.setText("Wybierz zamówienie z listy.");
            return;
        }
        detailsLabel.setText(details(order));
        if (!Objects.equals(itemsOrderId, order.id())) {
            long orderId = order.id();
            itemsOrderId = orderId;
            itemsTable.getItems().clear();
            UiTasks.run(() -> orderService.findItems(orderId), items -> {
                if (Objects.equals(itemsOrderId, orderId)) {
                    itemsTable.getItems().setAll(items);
                }
            });
        }
    }

    private static String details(Order order) {
        StringBuilder text = new StringBuilder(order.number() + " — " + Labels.deliveryType(order.deliveryType()));
        if (order.shippingAddress() != null) {
            text.append(", adres: ").append(order.shippingAddress());
        }
        if (order.paidAt() != null) {
            text.append(", opłacone: ").append(Labels.dateTime(order.paidAt()));
        }
        if (order.completedAt() != null) {
            text.append(", zrealizowane: ").append(Labels.dateTime(order.completedAt()));
        }
        return text.toString();
    }

    @FunctionalInterface
    private interface OrderAction {
        boolean apply(long orderId);
    }
}
