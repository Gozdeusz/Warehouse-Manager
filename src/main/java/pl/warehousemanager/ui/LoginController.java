package pl.warehousemanager.ui;

import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import pl.warehousemanager.service.AuthService;

public class LoginController {

    @FXML
    private Parent form;
    @FXML
    private TextField usernameField;
    @FXML
    private PasswordField passwordField;

    private final AuthService authService;
    private final Navigator navigator;

    public LoginController(AuthService authService, Navigator navigator) {
        this.authService = authService;
        this.navigator = navigator;
    }

    @FXML
    private void onLogin() {
        String username = usernameField.getText();
        String password = passwordField.getText();
        UiTasks.run(() -> authService.login(username, password), user -> navigator.showMain(), form);
    }
}
