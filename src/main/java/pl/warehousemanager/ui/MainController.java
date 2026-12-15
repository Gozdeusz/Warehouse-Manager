package pl.warehousemanager.ui;

import javafx.animation.AnimationTimer;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;
import pl.warehousemanager.model.OrderStatus;
import pl.warehousemanager.model.User;
import pl.warehousemanager.service.AuthService;
import pl.warehousemanager.service.SessionContext;

import java.util.List;

/** Main window: the menu on the left opens the modules in the content area. */
public class MainController {

    private static final PseudoClass CURRENT = PseudoClass.getPseudoClass("current");
    private static final double MENU_ICON_SIZE = 18;
    private static final double SLIDE_DISTANCE = 60;
    private static final Duration SLIDE_DURATION = Duration.millis(300);

    @FXML
    private ImageView logo;
    @FXML
    private Button homeButton;
    @FXML
    private Button productsButton;
    @FXML
    private Button deliveriesButton;
    @FXML
    private Button ordersButton;
    @FXML
    private Button historyButton;
    @FXML
    private Button statisticsButton;
    @FXML
    private Button settingsButton;
    @FXML
    private Button logoutButton;
    @FXML
    private Label userLabel;
    @FXML
    private VBox content;
    @FXML
    private Label pageTitle;
    @FXML
    private StackPane page;

    private final AuthService authService;
    private final SessionContext session;
    private final Navigator navigator;
    private List<Button> menu;
    private AnimationTimer slide;

    public MainController(AuthService authService, SessionContext session, Navigator navigator) {
        this.authService = authService;
        this.session = session;
        this.navigator = navigator;
    }

    @FXML
    private void initialize() {
        User user = session.requireUser();
        userLabel.setText(user.fullName() + "\n" + Labels.role(user.role()));
        settingsButton.setVisible(user.isAdmin());
        settingsButton.setManaged(user.isAdmin());
        logo.setImage(Icons.appLogo());
        setIcon(homeButton, "layout-dashboard");
        setIcon(productsButton, "package");
        setIcon(deliveriesButton, "truck-delivery");
        setIcon(ordersButton, "clipboard-list");
        setIcon(historyButton, "history");
        setIcon(statisticsButton, "chart-bar");
        setIcon(settingsButton, "settings");
        setIcon(logoutButton, "logout");
        menu = List.of(homeButton, productsButton, deliveriesButton, ordersButton, historyButton, statisticsButton,
                settingsButton);
        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(content.widthProperty());
        clip.heightProperty().bind(content.heightProperty());
        content.setClip(clip);
        onHome();
    }

    @FXML
    private void onHome() {
        DashboardController dashboard = navigator.controller(DashboardController.class);
        dashboard.setShortcuts(this::showProductsBelowMinStock, this::showOrdersAwaitingPayment);
        show(View.DASHBOARD, homeButton, dashboard);
    }

    @FXML
    private void onProducts() {
        show(View.PRODUCTS, productsButton);
    }

    @FXML
    private void onDeliveries() {
        show(View.DELIVERIES, deliveriesButton);
    }

    @FXML
    private void onOrders() {
        show(View.ORDERS, ordersButton);
    }

    @FXML
    private void onHistory() {
        show(View.HISTORY, historyButton);
    }

    @FXML
    private void onStatistics() {
        show(View.STATISTICS, statisticsButton);
    }

    @FXML
    private void onSettings() {
        show(View.SETTINGS, settingsButton);
    }

    @FXML
    private void onLogout() {
        authService.logout();
        navigator.showLogin();
    }

    private void showProductsBelowMinStock() {
        ProductsController products = navigator.controller(ProductsController.class);
        products.showBelowMinStockOnly();
        show(View.PRODUCTS, productsButton, products);
    }

    private void showOrdersAwaitingPayment() {
        OrderListController orders = navigator.controller(OrderListController.class);
        orders.showStatus(OrderStatus.NEW);
        show(View.ORDERS, ordersButton, orders);
    }

    private void show(View view, Button button) {
        page.getChildren().setAll(navigator.load(view));
        select(button, view);
    }

    /** Opens a module with a controller already given a starting setting. */
    private void show(View view, Button button, Object controller) {
        page.getChildren().setAll(navigator.load(view, controller));
        select(button, view);
    }

    /** Marks the module in the menu and shows its name above the content. */
    private void select(Button current, View view) {
        menu.forEach(button -> button.pseudoClassStateChanged(CURRENT, button == current));
        pageTitle.setText(view.title());
        slideIn();
    }

    /** E-40: the module slides out from under the menu and fades in, slowing down as it settles. */
    private void slideIn() {
        if (slide != null) {
            slide.stop();
        }
        slide = Animations.play(SLIDE_DURATION, shown -> {
            for (Node node : List.of(pageTitle, page)) {
                node.setTranslateX((shown - 1) * SLIDE_DISTANCE);
                node.setOpacity(shown);
            }
        });
    }

    private static void setIcon(Button button, String name) {
        button.setGraphic(Icons.of(name, MENU_ICON_SIZE));
    }
}
