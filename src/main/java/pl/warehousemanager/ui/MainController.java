package pl.warehousemanager.ui;

import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import pl.warehousemanager.model.User;
import pl.warehousemanager.service.AuthService;
import pl.warehousemanager.service.SessionContext;

import java.util.List;

/** Main window: the menu on the left opens the modules in the content area. */
public class MainController {

    private static final PseudoClass CURRENT = PseudoClass.getPseudoClass("current");
    private static final double MENU_ICON_SIZE = 18;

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
    private Button settingsButton;
    @FXML
    private Button logoutButton;
    @FXML
    private Label userLabel;
    @FXML
    private Label pageTitle;
    @FXML
    private StackPane page;

    private final AuthService authService;
    private final SessionContext session;
    private final Navigator navigator;
    private Node home;
    private List<Button> menu;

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
        setIcon(settingsButton, "settings");
        setIcon(logoutButton, "logout");
        menu = List.of(homeButton, productsButton, deliveriesButton, ordersButton, historyButton, settingsButton);
        home = page.getChildren().getFirst();
        onHome();
    }

    @FXML
    private void onHome() {
        page.getChildren().setAll(home);
        select(homeButton, View.MAIN);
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
    private void onSettings() {
        show(View.SETTINGS, settingsButton);
    }

    @FXML
    private void onLogout() {
        authService.logout();
        navigator.showLogin();
    }

    private void show(View view, Button button) {
        page.getChildren().setAll(navigator.load(view));
        select(button, view);
    }

    /** Marks the module in the menu and shows its name above the content. */
    private void select(Button current, View view) {
        menu.forEach(button -> button.pseudoClassStateChanged(CURRENT, button == current));
        pageTitle.setText(view.title());
    }

    private static void setIcon(Button button, String name) {
        button.setGraphic(Icons.of(name, MENU_ICON_SIZE));
    }
}
