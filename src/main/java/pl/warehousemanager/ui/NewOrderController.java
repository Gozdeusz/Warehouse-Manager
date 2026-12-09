package pl.warehousemanager.ui;

import javafx.collections.ListChangeListener;
import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.DeliveryType;
import pl.warehousemanager.model.NewOrder;
import pl.warehousemanager.model.OrderLine;
import pl.warehousemanager.model.Product;
import pl.warehousemanager.service.OrderService;
import pl.warehousemanager.service.ProductService;

import java.math.BigDecimal;
import java.util.List;

/** New order: lines are collected here; the service checks availability and takes the prices when saving. */
public class NewOrderController {

    @FXML
    private Parent root;
    @FXML
    private ComboBox<DeliveryType> deliveryTypeBox;
    @FXML
    private TextField customerNameField;
    @FXML
    private TextField customerPhoneField;
    @FXML
    private TextField shippingAddressField;
    @FXML
    private ComboBox<Product> productBox;
    @FXML
    private TextField quantityField;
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
    private TableColumn<Row, String> valueColumn;
    @FXML
    private Button removeButton;
    @FXML
    private Label totalLabel;
    @FXML
    private Label statusLabel;

    private final OrderService orderService;
    private final ProductService productService;

    public NewOrderController(OrderService orderService, ProductService productService) {
        this.orderService = orderService;
        this.productService = productService;
    }

    @FXML
    private void initialize() {
        Tables.column(skuColumn, row -> row.product().sku());
        Tables.column(productColumn, row -> row.product().name());
        Tables.column(quantityColumn, row -> String.valueOf(row.quantity()));
        Tables.column(priceColumn, row -> Labels.money(row.product().salePrice()));
        Tables.column(valueColumn, row -> Labels.money(row.value()));
        deliveryTypeBox.getItems().setAll(DeliveryType.values());
        deliveryTypeBox.setConverter(Labels.converter(Labels::deliveryType));
        deliveryTypeBox.setValue(DeliveryType.PICKUP);
        shippingAddressField.disableProperty()
                .bind(deliveryTypeBox.valueProperty().isNotEqualTo(DeliveryType.SHIPPING));
        productBox.setConverter(Labels.converter(Labels::productWithAvailability));
        removeButton.disableProperty().bind(linesTable.getSelectionModel().selectedItemProperty().isNull());
        linesTable.getItems().addListener((ListChangeListener<Row>) change -> updateTotal());
        updateTotal();
        reloadProducts();
    }

    /** Loads the active products with their current availability. */
    void reloadProducts() {
        UiTasks.run(productService::findActive, products -> productBox.getItems().setAll(products));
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
            if (quantity <= 0) {
                Dialogs.showWarning("Ilość musi być większa od zera.");
                return;
            }
            if (quantity > product.availableQuantity()) {
                Dialogs.showWarning("Dostępne: " + product.availableQuantity() + " szt. produktu " + product.name() + ".");
                return;
            }
            linesTable.getItems().add(new Row(product, quantity));
            productBox.setValue(null);
            quantityField.clear();
        } catch (ValidationException e) {
            Dialogs.showWarning(e.getMessage());
        }
    }

    @FXML
    private void onRemoveLine() {
        linesTable.getItems().remove(linesTable.getSelectionModel().getSelectedItem());
    }

    @FXML
    private void onSave() {
        NewOrder order = new NewOrder(deliveryTypeBox.getValue(), customerNameField.getText(),
                customerPhoneField.getText(), shippingAddressField.getText(),
                linesTable.getItems().stream().map(Row::toLine).toList());
        UiTasks.run(() -> orderService.create(order), created -> {
            clearForm();
            statusLabel.setText("Utworzono zamówienie " + created.number() + " na kwotę "
                    + Labels.money(created.totalAmount()) + " zł. Rezerwacja do "
                    + Labels.dateTime(created.reservedUntil()) + ".");
            reloadProducts();
        }, error -> {
            Dialogs.showError(error);
            reloadProducts();
        }, root);
    }

    @FXML
    private void onClear() {
        clearForm();
        statusLabel.setText("");
    }

    private void clearForm() {
        deliveryTypeBox.setValue(DeliveryType.PICKUP);
        List.of(customerNameField, customerPhoneField, shippingAddressField, quantityField).forEach(TextField::clear);
        productBox.setValue(null);
        linesTable.getItems().clear();
    }

    private void updateTotal() {
        BigDecimal total = linesTable.getItems().stream().map(Row::value).reduce(BigDecimal.ZERO, BigDecimal::add);
        totalLabel.setText("Suma według cen katalogowych: " + Labels.money(total) + " zł");
    }

    /** One line typed into the form, not saved yet. */
    private record Row(Product product, int quantity) {

        BigDecimal value() {
            return product.salePrice().multiply(BigDecimal.valueOf(quantity));
        }

        OrderLine toLine() {
            return new OrderLine(product.id(), quantity);
        }
    }
}
