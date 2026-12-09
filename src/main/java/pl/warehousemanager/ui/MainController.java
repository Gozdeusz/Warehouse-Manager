package pl.warehousemanager.ui;

import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import pl.warehousemanager.model.User;
import pl.warehousemanager.service.AuthService;
import pl.warehousemanager.service.SessionContext;

import java.util.List;

/** Main window: top menu and a content area where module views are loaded. */
public class MainController {

    @FXML
    private BorderPane root;
    @FXML
    private Label userLabel;
    @FXML
    private Button dictionariesButton;
    @FXML
    private Button usersButton;

    private final AuthService authService;
    private final SessionContext session;
    private final Navigator navigator;
    private Node home;

    public MainController(AuthService authService, SessionContext session, Navigator navigator) {
        this.authService = authService;
        this.session = session;
        this.navigator = navigator;
    }

    @FXML
    private void initialize() {
        User user = session.requireUser();
        userLabel.setText("Zalogowany: " + user.fullName() + " (" + Labels.role(user.role()) + ")");
        List.of(dictionariesButton, usersButton).forEach(button -> {
            button.setVisible(user.isAdmin());
            button.setManaged(user.isAdmin());
        });
        home = root.getCenter();
    }

    @FXML
    private void onHome() {
        root.setCenter(home);
    }

    @FXML
    private void onProducts() {
        show(View.PRODUCTS);
    }

    @FXML
    private void onDeliveries() {
        show(View.DELIVERIES);
    }

    @FXML
    private void onOrders() {
        show(View.ORDERS);
    }

    @FXML
    private void onHistory() {
        show(View.HISTORY);
    }

    @FXML
    private void onDictionaries() {
        show(View.DICTIONARIES);
    }

    @FXML
    private void onUsers() {
        show(View.USERS);
    }

    @FXML
    private void onLogout() {
        authService.logout();
        navigator.showLogin();
    }

    private void show(View view) {
        root.setCenter(navigator.load(view));
    }
}
