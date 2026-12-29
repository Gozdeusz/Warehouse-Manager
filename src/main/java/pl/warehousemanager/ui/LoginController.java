package pl.warehousemanager.ui;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.image.ImageView;
import pl.warehousemanager.service.AuthService;

import java.util.concurrent.CompletableFuture;

/** Login screen; a successful login opens the main window. */
public class LoginController {

    @FXML
    private Parent form;
    @FXML
    private ImageView logo;
    @FXML
    private TextField usernameField;
    @FXML
    private PasswordField passwordField;

    private final AuthService authService;
    private final CompletableFuture<Void> database;
    private final Navigator navigator;

    public LoginController(AuthService authService, CompletableFuture<Void> database, Navigator navigator) {
        this.authService = authService;
        this.database = database;
        this.navigator = navigator;
    }

    @FXML
    private void initialize() {
        logo.setImage(Icons.loginLogo());
    }

    /** The window opens while the database is still being prepared, so a quick login waits for it. */
    @FXML
    private void onLogin() {
        String username = usernameField.getText();
        String password = passwordField.getText();
        form.setDisable(true);
        database.thenRunAsync(() -> UiTasks.run(() -> authService.login(username, password),
                user -> navigator.showMain(), form), Platform::runLater);
    }
}
