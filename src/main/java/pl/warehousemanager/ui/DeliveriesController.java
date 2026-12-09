package pl.warehousemanager.ui;

import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.DeliveryLine;
import pl.warehousemanager.model.Product;
import pl.warehousemanager.model.Supplier;
import pl.warehousemanager.service.DeliveryService;
import pl.warehousemanager.service.ProductService;
import pl.warehousemanager.service.SupplierService;

import java.math.BigDecimal;
import java.util.List;

/** Receiving a delivery: items are collected in the table and saved together by the service. */
public class DeliveriesController {

    @FXML
    private Parent root;
    @FXML
    private ComboBox<Supplier> supplierBox;
    @FXML
    private ComboBox<Product> productBox;
    @FXML
    private TextField quantityField;
    @FXML
    private TextField priceField;
    @FXML
    private TableView<Row> linesTable;
    @FXML
    private TableColumn<Row, String> skuColumn;
    @FXML
    private TableColumn<Row, String> productColumn;
    @FXML
    private TableColumn<Row, String> quantityColumn;
    @FXML
    private TableColumn<Row, String> priceColumn;
    @FXML
    private Button removeButton;
    @FXML
    private Label statusLabel;

    private final DeliveryService deliveryService;
    private final SupplierService supplierService;
    private final ProductService productService;

    public DeliveriesController(DeliveryService deliveryService, SupplierService supplierService,
                                ProductService productService) {
        this.deliveryService = deliveryService;
        this.supplierService = supplierService;
        this.productService = productService;
    }

    @FXML
    private void initialize() {
        Tables.column(skuColumn, row -> row.product().sku());
        Tables.column(productColumn, row -> row.product().name());
        Tables.column(quantityColumn, row -> String.valueOf(row.quantity()));
        Tables.column(priceColumn, row -> Labels.money(row.price()));
        supplierBox.setConverter(Labels.converter(Supplier::name));
        productBox.setConverter(Labels.converter(Labels::product));
        removeButton.disableProperty().bind(linesTable.getSelectionModel().selectedItemProperty().isNull());

        UiTasks.run(() -> new Choices(supplierService.findActive(), productService.findActive()), choices -> {
            supplierBox.getItems().setAll(choices.suppliers());
            productBox.getItems().setAll(choices.products());
        }, root);
    }

    @FXML
    private void onAddLine() {
        Product product = productBox.getValue();
        if (product == null) {
            Dialogs.showWarning("Wybierz produkt.");
            return;
        }
        if (linesTable.getItems().stream().anyMatch(row -> row.product().id() == product.id())) {
            Dialogs.showWarning("Ten produkt jest już na liście pozycji.");
            return;
        }
        try {
            int quantity = Inputs.integer(quantityField.getText(), "Ilość");
            BigDecimal price = Inputs.price(priceField.getText(), "Cena zakupu");
            linesTable.getItems().add(new Row(product, quantity, price));
            productBox.setValue(null);
            quantityField.clear();
            priceField.clear();
        } catch (ValidationException e) {
            Dialogs.showWarning(e.getMessage());
        }
    }

    @FXML
    private void onRemoveLine() {
        linesTable.getItems().remove(linesTable.getSelectionModel().getSelectedItem());
    }

    @FXML
    private void onReceive() {
        Supplier supplier = supplierBox.getValue();
        Long supplierId = supplier == null ? null : supplier.id();
        List<DeliveryLine> lines = linesTable.getItems().stream().map(Row::toLine).toList();
        UiTasks.run(() -> deliveryService.receive(supplierId, lines), number -> {
            linesTable.getItems().clear();
            statusLabel.setText("Przyjęto dostawę " + number + ".");
        }, root);
    }

    @FXML
    private void onClear() {
        linesTable.getItems().clear();
        supplierBox.setValue(null);
        statusLabel.setText("");
    }

    private record Choices(List<Supplier> suppliers, List<Product> products) {
    }

    /** One item typed into the form, not saved yet. */
    private record Row(Product product, int quantity, BigDecimal price) {

        DeliveryLine toLine() {
            return new DeliveryLine(product.id(), quantity, price);
        }
    }
}
