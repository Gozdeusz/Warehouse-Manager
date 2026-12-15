package pl.warehousemanager.ui;

import javafx.animation.AnimationTimer;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.util.Duration;
import pl.warehousemanager.model.DashboardSummary;
import pl.warehousemanager.model.Order;
import pl.warehousemanager.model.OrderStatus;
import pl.warehousemanager.model.StockMovement;
import pl.warehousemanager.service.StatisticsService;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * Main panel (REQ 3.6): the key figures and the latest orders and stock movements. The tiles with an arrow open
 * the products below their minimum and the orders awaiting payment (E-36). The figures run up from zero (E-43).
 */
public class DashboardController {

    private static final PseudoClass WARNING = PseudoClass.getPseudoClass("warning");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final double ARROW_SIZE = 18;
    private static final Duration RUN_UP = Duration.seconds(1);

    @FXML
    private Parent root;
    @FXML
    private Label updatedLabel;
    @FXML
    private Label activeProductsLabel;
    @FXML
    private Node belowMinStockTile;
    @FXML
    private Label belowMinStockArrow;
    @FXML
    private Label belowMinStockLabel;
    @FXML
    private Node awaitingPaymentTile;
    @FXML
    private Label awaitingPaymentArrow;
    @FXML
    private Label awaitingPaymentLabel;
    @FXML
    private Label revenueTodayLabel;
    @FXML
    private TableView<Order> ordersTable;
    @FXML
    private TableColumn<Order, String> orderNumberColumn;
    @FXML
    private TableColumn<Order, String> customerColumn;
    @FXML
    private TableColumn<Order, OrderStatus> orderStatusColumn;
    @FXML
    private TableColumn<Order, BigDecimal> totalColumn;
    @FXML
    private TableView<StockMovement> movementsTable;
    @FXML
    private TableColumn<StockMovement, String> movementDateColumn;
    @FXML
    private TableColumn<StockMovement, String> movementProductColumn;
    @FXML
    private TableColumn<StockMovement, String> movementTypeColumn;
    @FXML
    private TableColumn<StockMovement, Integer> movementDeltaColumn;

    private final StatisticsService statisticsService;
    private Runnable showBelowMinStock = () -> { };
    private Runnable showAwaitingPayment = () -> { };
    private AnimationTimer runUp;

    public DashboardController(StatisticsService statisticsService) {
        this.statisticsService = statisticsService;
    }

    /** What the tiles with an arrow open; the main window passes it before the view is loaded. */
    void setShortcuts(Runnable belowMinStock, Runnable awaitingPayment) {
        showBelowMinStock = belowMinStock;
        showAwaitingPayment = awaitingPayment;
    }

    @FXML
    private void initialize() {
        Tables.column(orderNumberColumn, Order::number);
        Tables.column(customerColumn, Order::customerName);
        Tables.orderStatus(orderStatusColumn, Order::status);
        Tables.number(totalColumn, Order::totalAmount, Labels::money);
        Tables.column(movementDateColumn, movement -> Labels.dateTime(movement.createdAt()));
        Tables.column(movementProductColumn, StockMovement::productName);
        Tables.column(movementTypeColumn, movement -> Labels.movementType(movement.type()));
        Tables.number(movementDeltaColumn, StockMovement::quantityDelta, Labels::delta);
        belowMinStockArrow.setGraphic(Icons.of("arrow-right", ARROW_SIZE));
        awaitingPaymentArrow.setGraphic(Icons.of("arrow-right", ARROW_SIZE));
        Tooltip.install(belowMinStockTile, new Tooltip("Pokaż produkty poniżej progu minimalnego"));
        Tooltip.install(awaitingPaymentTile, new Tooltip("Pokaż zamówienia oczekujące na płatność"));
        refresh();
    }

    @FXML
    private void onRefresh() {
        refresh();
    }

    @FXML
    private void onBelowMinStock() {
        showBelowMinStock.run();
    }

    @FXML
    private void onAwaitingPayment() {
        showAwaitingPayment.run();
    }

    private void refresh() {
        UiTasks.run(statisticsService::dashboard, this::show, root);
    }

    private void show(DashboardSummary summary) {
        if (runUp != null) {
            runUp.stop();
        }
        runUp = Animations.play(RUN_UP, part -> showFigures(summary, part));
        belowMinStockLabel.pseudoClassStateChanged(WARNING, summary.productsBelowMinStock() > 0);
        Tables.replaceRows(ordersTable, summary.recentOrders());
        Tables.replaceRows(movementsTable, summary.recentMovements());
        updatedLabel.setText("Stan na " + LocalTime.now().format(TIME));
    }

    /** Part of each figure, from 0 to 1. */
    private void showFigures(DashboardSummary summary, double part) {
        activeProductsLabel.setText(String.valueOf(Math.round(summary.activeProducts() * part)));
        belowMinStockLabel.setText(String.valueOf(Math.round(summary.productsBelowMinStock() * part)));
        awaitingPaymentLabel.setText(String.valueOf(Math.round(summary.ordersAwaitingPayment() * part)));
        revenueTodayLabel.setText(Labels.money(summary.revenueToday().multiply(BigDecimal.valueOf(part))) + " zł");
    }
}
