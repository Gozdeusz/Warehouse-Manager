package pl.warehousemanager.ui;

import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import pl.warehousemanager.model.Supplier;
import pl.warehousemanager.model.SupplierData;
import pl.warehousemanager.service.Phones;
import pl.warehousemanager.service.SupplierService;

import java.util.List;
import java.util.Objects;

/** Settings tab with the suppliers: a list and a form to add, edit and deactivate them. */
public class SuppliersController {

    @FXML
    private Parent root;
    @FXML
    private TableView<Supplier> table;
    @FXML
    private TableColumn<Supplier, String> nameColumn;
    @FXML
    private TableColumn<Supplier, String> phoneColumn;
    @FXML
    private TableColumn<Supplier, String> emailColumn;
    @FXML
    private TableColumn<Supplier, String> addressColumn;
    @FXML
    private TableColumn<Supplier, String> activeColumn;
    @FXML
    private TextField nameField;
    @FXML
    private TextField phoneField;
    @FXML
    private TextField emailField;
    @FXML
    private TextField addressField;
    @FXML
    private Button saveButton;
    @FXML
    private Button activeButton;
    @FXML
    private Label statusLabel;

    private final SupplierService supplierService;

    public SuppliersController(SupplierService supplierService) {
        this.supplierService = supplierService;
    }

    @FXML
    private void initialize() {
        Tables.column(nameColumn, Supplier::name);
        Tables.column(phoneColumn, supplier -> Objects.toString(supplier.phone(), ""));
        Tables.column(emailColumn, supplier -> Objects.toString(supplier.email(), ""));
        Tables.column(addressColumn, supplier -> Objects.toString(supplier.address(), ""));
        Tables.column(activeColumn, supplier -> Labels.yesNo(supplier.active()));

        ReadOnlyObjectProperty<Supplier> selected = table.getSelectionModel().selectedItemProperty();
        saveButton.disableProperty().bind(selected.isNull());
        activeButton.disableProperty().bind(selected.isNull());
        selected.addListener((observable, previous, supplier) -> showInForm(supplier));
        refresh();
    }

    @FXML
    private void onAdd() {
        SupplierData data = readForm();
        UiTasks.run(() -> supplierService.add(data), supplier -> {
            statusLabel.setText("Dodano dostawcę " + supplier.name() + ".");
            clearForm();
            refresh();
        }, root);
    }

    @FXML
    private void onSave() {
        Supplier supplier = table.getSelectionModel().getSelectedItem();
        SupplierData data = readForm();
        UiTasks.run(() -> supplierService.update(supplier.id(), data), saved -> {
            statusLabel.setText("Zapisano zmiany dostawcy " + saved.name() + ".");
            refresh();
        }, root);
    }

    @FXML
    private void onToggleActive() {
        Supplier supplier = table.getSelectionModel().getSelectedItem();
        UiTasks.run(() -> supplierService.setActive(supplier.id(), !supplier.active()), changed -> {
            statusLabel.setText((changed.active() ? "Aktywowano dostawcę " : "Dezaktywowano dostawcę ")
                    + changed.name() + ".");
            refresh();
        }, root);
    }

    @FXML
    private void onClearForm() {
        table.getSelectionModel().clearSelection();
        clearForm();
    }

    @FXML
    private void onRefresh() {
        refresh();
    }

    private void refresh() {
        UiTasks.run(supplierService::findAll, suppliers -> Tables.replaceRows(table, suppliers), root);
    }

    private void showInForm(Supplier supplier) {
        if (supplier == null) {
            return;
        }
        nameField.setText(supplier.name());
        phoneField.setText(Phones.local(supplier.phone()));
        emailField.setText(Objects.toString(supplier.email(), ""));
        addressField.setText(Objects.toString(supplier.address(), ""));
        activeButton.setText(supplier.active() ? "Dezaktywuj" : "Aktywuj");
    }

    private void clearForm() {
        List.of(nameField, phoneField, emailField, addressField).forEach(TextField::clear);
        activeButton.setText("Dezaktywuj");
    }

    private SupplierData readForm() {
        return new SupplierData(nameField.getText(), phoneField.getText(), emailField.getText(),
                addressField.getText());
    }
}
