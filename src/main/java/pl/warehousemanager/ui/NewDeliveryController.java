package pl.warehousemanager.ui;

import javafx.beans.binding.Bindings;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.DeliveryLine;
import pl.warehousemanager.model.Product;
import pl.warehousemanager.model.Supplier;
import pl.warehousemanager.service.DeliveryService;
import pl.warehousemanager.service.ProductService;
import pl.warehousemanager.service.SupplierService;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Ordering goods from a supplier in a window of its own (E-39, E-40): the supplier is chosen first, then products are
 * added from a list with a search like in the order window (E-41), with the quantity and purchase price typed in their
 * rows. The items are saved together by the service as a delivery waiting for receipt. The stock does not change.
 */
public class NewDeliveryController {

    private static final double MIN_WIDTH = 820;
    private static final double MIN_HEIGHT = 660;

    @FXML
    private Parent root;
    @FXML
    private ComboBox<Supplier> supplierBox;
    @FXML
    private VBox productsBox;
    @FXML
    private TextField searchField;
    @FXML
    private TableView<Product> productsTable;
    @FXML
    private TableColumn<Product, String> skuColumn;
    @FXML
    private TableColumn<Product, String> nameColumn;
    @FXML
    private TableColumn<Product, String> availableColumn;
    @FXML
    private TableColumn<Product, Product> quantityColumn;
    @FXML
    private TableColumn<Product, Product> priceColumn;
    @FXML
    private TableColumn<Product, Product> addColumn;
    @FXML
    private TableView<Row> linesTable;
    @FXML
    private Label placeholderLabel;
    @FXML
    private TableColumn<Row, String> lineSkuColumn;
    @FXML
    private TableColumn<Row, String> lineNameColumn;
    @FXML
    private TableColumn<Row, String> lineQuantityColumn;
    @FXML
    private TableColumn<Row, String> linePriceColumn;
    @FXML
    private TableColumn<Row, String> lineValueColumn;
    @FXML
    private Button removeButton;
    @FXML
    private Label totalLabel;
    @FXML
    private Button orderButton;

    private final DeliveryService deliveryService;
    private final SupplierService supplierService;
    private final ProductService productService;
    private final ObservableList<Product> products = FXCollections.observableArrayList();
    private final Map<Long, String> typedQuantities = new HashMap<>();
    private final Map<Long, String> typedPrices = new HashMap<>();
    private Stage window;
    private boolean busy;
    private String orderedNumber;

    public NewDeliveryController(DeliveryService deliveryService, SupplierService supplierService,
                                 ProductService productService) {
        this.deliveryService = deliveryService;
        this.supplierService = supplierService;
        this.productService = productService;
    }

    @FXML
    private void initialize() {
        supplierBox.setConverter(Labels.converter(Supplier::name));
        productsBox.disableProperty().bind(supplierBox.valueProperty().isNull());

        Tables.column(skuColumn, Product::sku);
        Tables.column(nameColumn, Product::name);
        Tables.column(availableColumn, product -> String.valueOf(product.availableQuantity()));
        Tables.field(quantityColumn, typedQuantities, "", this::add, product -> false);
        Tables.field(priceColumn, typedPrices, "opcjonalnie", this::add, product -> false);
        Tables.button(addColumn, "Dodaj", "Dodaj do zamówienia", this::add, product -> false);
        FilteredList<Product> shownProducts = new FilteredList<>(products);
        productsTable.setItems(shownProducts);
        Tables.search(searchField, shownProducts, Product::name, Product::sku);

        Tables.column(lineSkuColumn, row -> row.product().sku());
        Tables.column(lineNameColumn, row -> row.product().name());
        Tables.column(lineQuantityColumn, row -> String.valueOf(row.quantity()));
        Tables.column(linePriceColumn, row -> price(row.price()));
        Tables.column(lineValueColumn, row -> price(row.value()));
        placeholderLabel.textProperty().bind(Bindings.when(supplierBox.valueProperty().isNull())
                .then("Najpierw wybierz dostawcę.")
                .otherwise("Wpisz ilość przy produkcie i użyj „Dodaj”."));
        removeButton.disableProperty().bind(linesTable.getSelectionModel().selectedItemProperty().isNull());
        orderButton.disableProperty().bind(Bindings.isEmpty(linesTable.getItems()));
        linesTable.getItems().addListener((ListChangeListener<Row>) change -> showTotal());
        showTotal();
        loadChoices();
    }

    /** Shows the window and returns once it is closed. */
    void showAndWait(Stage window) {
        this.window = window;
        window.setMinWidth(MIN_WIDTH);
        window.setMinHeight(MIN_HEIGHT);
        window.setOnCloseRequest(event -> {
            event.consume(); // typed items are given up only after a question
            requestClose();
        });
        window.getScene().addEventHandler(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                event.consume();
                requestClose();
            }
        });
        window.showAndWait();
    }

    /** The number of the delivery ordered in the window, for the list; null when nothing was ordered. */
    String orderedNumber() {
        return orderedNumber;
    }

    /** "Dodaj" of a product or Enter in its fields. */
    private void add(Product product) {
        if (linesTable.getItems().stream().anyMatch(row -> row.product().id() == product.id())) {
            Dialogs.showWarning("Ten produkt jest już na liście pozycji.");
            return;
        }
        try {
            int quantity = Inputs.integer(typedQuantities.get(product.id()), "Ilość");
            DeliveryService.checkQuantity(quantity);
            BigDecimal price = Inputs.price(typedPrices.get(product.id()), "Cena zakupu");
            linesTable.getItems().add(new Row(product, quantity, price));
            typedQuantities.remove(product.id());
            typedPrices.remove(product.id());
            productsTable.refresh(); // empties the fields of the added product
            searchField.requestFocus(); // ready to look for the next one
        } catch (ValidationException e) {
            Dialogs.showWarning(e.getMessage());
        }
    }

    @FXML
    private void onRemoveLine() {
        linesTable.getItems().remove(linesTable.getSelectionModel().getSelectedItem());
    }

    @FXML
    private void onOrder() {
        Supplier supplier = supplierBox.getValue();
        Long supplierId = supplier == null ? null : supplier.id();
        List<DeliveryLine> lines = linesTable.getItems().stream().map(Row::toLine).toList();
        busy = true;
        UiTasks.run(() -> deliveryService.order(supplierId, lines), number -> {
            orderedNumber = number;
            window.close();
        }, error -> {
            busy = false;
            Dialogs.showError(error);
            loadChoices(); // e.g. the supplier or a product was deactivated meanwhile
        }, root);
    }

    @FXML
    private void onCancel() {
        requestClose();
    }

    private void requestClose() {
        if (busy) {
            return; // the order is being saved
        }
        if (linesTable.getItems().isEmpty()
                || Dialogs.confirm("Zamknąć bez złożenia zamówienia? Wpisane pozycje nie zostaną zapisane.")) {
            window.close();
        }
    }

    /** Keeps the chosen supplier while it is still active. */
    private void loadChoices() {
        UiTasks.run(() -> new Choices(supplierService.findActive(), productService.findActive()), choices -> {
            Supplier chosen = supplierBox.getValue();
            supplierBox.getItems().setAll(choices.suppliers());
            supplierBox.setValue(chosen == null ? null : choices.suppliers().stream()
                    .filter(supplier -> supplier.id() == chosen.id())
                    .findFirst()
                    .orElse(null));
            products.setAll(choices.products());
        }, root);
    }

    /** Adds up the items with a purchase price, like the delivery list. */
    private void showTotal() {
        BigDecimal total = linesTable.getItems().stream()
                .map(Row::value)
                .filter(Objects::nonNull)
                .reduce(BigDecimal::add)
                .orElse(null);
        totalLabel.setText(total == null ? "" : "Razem: " + Labels.money(total) + " zł");
    }

    private static String price(BigDecimal value) {
        return value == null ? "—" : Labels.money(value);
    }

    private record Choices(List<Supplier> suppliers, List<Product> products) {
    }

    /** One item typed into the window, not saved yet. */
    private record Row(Product product, int quantity, BigDecimal price) {

        BigDecimal value() {
            return price == null ? null : price.multiply(BigDecimal.valueOf(quantity));
        }

        DeliveryLine toLine() {
            return new DeliveryLine(product.id(), quantity, price);
        }
    }
}
