package pl.warehousemanager.ui;

import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import pl.warehousemanager.model.Role;
import pl.warehousemanager.model.User;
import pl.warehousemanager.service.SessionContext;
import pl.warehousemanager.service.UserService;

/** Settings tab with the user accounts: a list, a new account, role changes and deactivation. */
public class UsersController {

    @FXML
    private Parent root;
    @FXML
    private TableView<User> table;
    @FXML
    private TableColumn<User, String> usernameColumn;
    @FXML
    private TableColumn<User, String> fullNameColumn;
    @FXML
    private TableColumn<User, String> roleColumn;
    @FXML
    private TableColumn<User, String> activeColumn;
    @FXML
    private TableColumn<User, String> createdAtColumn;
    @FXML
    private Button roleButton;
    @FXML
    private Button activeButton;
    @FXML
    private TextField usernameField;
    @FXML
    private TextField fullNameField;
    @FXML
    private PasswordField passwordField;
    @FXML
    private ComboBox<Role> roleBox;
    @FXML
    private Label statusLabel;

    private final UserService userService;
    private final SessionContext session;
    private final Navigator navigator;

    public UsersController(UserService userService, SessionContext session, Navigator navigator) {
        this.userService = userService;
        this.session = session;
        this.navigator = navigator;
    }

    @FXML
    private void initialize() {
        Tables.column(usernameColumn, User::username);
        Tables.column(fullNameColumn, User::fullName);
        Tables.column(roleColumn, user -> Labels.role(user.role()));
        Tables.column(activeColumn, user -> Labels.yesNo(user.active()));
        Tables.column(createdAtColumn, user -> Labels.dateTime(user.createdAt()));

        roleBox.getItems().setAll(Role.values());
        roleBox.setConverter(Labels.converter(Labels::role));
        roleBox.setValue(Role.EMPLOYEE);

        ReadOnlyObjectProperty<User> selected = table.getSelectionModel().selectedItemProperty();
        roleButton.disableProperty().bind(selected.isNull());
        activeButton.disableProperty().bind(selected.isNull());
        selected.addListener((observable, previous, user) -> updateActionLabels(user));
        updateActionLabels(null);
        refresh();
    }

    @FXML
    private void onRefresh() {
        refresh();
    }

    @FXML
    private void onAdd() {
        String username = usernameField.getText();
        String fullName = fullNameField.getText();
        String password = passwordField.getText();
        Role role = roleBox.getValue();
        UiTasks.run(() -> userService.addUser(username, fullName, password, role), user -> {
            usernameField.clear();
            fullNameField.clear();
            passwordField.clear();
            statusLabel.setText("Dodano konto " + user.username() + ".");
            refresh();
        }, root);
    }

    @FXML
    private void onChangeRole() {
        User user = table.getSelectionModel().getSelectedItem();
        Role newRole = otherRole(user.role());
        UiTasks.run(() -> userService.changeRole(user.id(), newRole), this::afterChange, root);
    }

    @FXML
    private void onToggleActive() {
        User user = table.getSelectionModel().getSelectedItem();
        UiTasks.run(() -> userService.setActive(user.id(), !user.active()), this::afterChange, root);
    }

    private void afterChange(User changed) {
        if (session.currentUser().isEmpty()) {
            Dialogs.showInfo("Twoje konto zostało dezaktywowane. Nastąpiło wylogowanie.");
            navigator.showLogin();
        } else if (!session.isAdmin()) {
            Dialogs.showInfo("Nie masz już roli administratora.");
            navigator.showMain();
        } else {
            statusLabel.setText("Zapisano zmiany konta " + changed.username() + ".");
            refresh();
        }
    }

    private void refresh() {
        UiTasks.run(userService::findAll, users -> Tables.replaceRows(table, users), root);
    }

    private void updateActionLabels(User user) {
        roleButton.setText(user == null ? "Zmień rolę" : "Zmień rolę na: " + Labels.role(otherRole(user.role())));
        activeButton.setText(user != null && !user.active() ? "Aktywuj" : "Dezaktywuj");
    }

    private static Role otherRole(Role role) {
        return role == Role.ADMIN ? Role.EMPLOYEE : Role.ADMIN;
    }
}
