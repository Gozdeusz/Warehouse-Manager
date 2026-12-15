package pl.warehousemanager.ui;

import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.util.StringConverter;
import pl.warehousemanager.model.DictionaryItem;
import pl.warehousemanager.model.DictionaryType;
import pl.warehousemanager.model.Product;
import pl.warehousemanager.model.ProductData;
import pl.warehousemanager.model.ProductFilter;
import pl.warehousemanager.service.DictionaryService;
import pl.warehousemanager.service.ProductService;
import pl.warehousemanager.service.SessionContext;

import java.math.BigDecimal;
import java.util.List;

/** Catalog for everyone; the edit form is shown only to administrators (the service checks the role anyway). */
public class ProductsController {

    @FXML
    private Parent root;
    @FXML
    private TextField searchField;
    @FXML
    private ComboBox<DictionaryItem> categoryFilter;
    @FXML
    private ComboBox<DictionaryItem> manufacturerFilter;
    @FXML
    private CheckBox belowMinStockFilter;
    @FXML
    private TableView<Product> table;
    @FXML
    private TableColumn<Product, String> skuColumn;
    @FXML
    private TableColumn<Product, String> nameColumn;
    @FXML
    private TableColumn<Product, String> categoryColumn;
    @FXML
    private TableColumn<Product, String> manufacturerColumn;
    @FXML
    private TableColumn<Product, BigDecimal> purchasePriceColumn;
    @FXML
    private TableColumn<Product, BigDecimal> salePriceColumn;
    @FXML
    private TableColumn<Product, Integer> physicalColumn;
    @FXML
    private TableColumn<Product, Integer> reservedColumn;
    @FXML
    private TableColumn<Product, Integer> availableColumn;
    @FXML
    private TableColumn<Product, Integer> minStockColumn;
    @FXML
    private TableColumn<Product, String> activeColumn;
    @FXML
    private Node adminPane;
    @FXML
    private TextField skuField;
    @FXML
    private TextField nameField;
    @FXML
    private ComboBox<DictionaryItem> categoryBox;
    @FXML
    private ComboBox<DictionaryItem> manufacturerBox;
    @FXML
    private TextField purchasePriceField;
    @FXML
    private TextField salePriceField;
    @FXML
    private TextField minStockField;
    @FXML
    private Button saveButton;
    @FXML
    private Button activeButton;
    @FXML
    private Label statusLabel;

    private final ProductService productService;
    private final DictionaryService dictionaryService;
    private final SessionContext session;
    private final ObservableList<Product> products = FXCollections.observableArrayList();
    private boolean startBelowMinStock;

    public ProductsController(ProductService productService, DictionaryService dictionaryService,
                              SessionContext session) {
        this.productService = productService;
        this.dictionaryService = dictionaryService;
        this.session = session;
    }

    /** Opens the catalog with only the products below their minimum, as counted on the main panel. */
    void showBelowMinStockOnly() {
        startBelowMinStock = true;
    }

    @FXML
    private void initialize() {
        Tables.column(skuColumn, Product::sku);
        Tables.column(nameColumn, Product::name);
        Tables.column(categoryColumn, Product::categoryName);
        Tables.column(manufacturerColumn, Product::manufacturerName);
        Tables.number(purchasePriceColumn, Product::purchasePrice, Labels::money);
        Tables.number(salePriceColumn, Product::salePrice, Labels::money);
        Tables.number(physicalColumn, Product::physicalStock, String::valueOf);
        Tables.number(reservedColumn, Product::reservedQuantity, String::valueOf);
        Tables.number(availableColumn, Product::availableQuantity, String::valueOf);
        Tables.number(minStockColumn, Product::minStock, String::valueOf);
        Tables.column(activeColumn, product -> Labels.yesNo(product.active()));
        Tables.rows(table, products);

        StringConverter<DictionaryItem> names = Labels.converter(DictionaryItem::name);
        List.of(categoryBox, manufacturerBox).forEach(box -> box.setConverter(names));
        Labels.filter(categoryFilter, DictionaryItem::name);
        Labels.filter(manufacturerFilter, DictionaryItem::name);
        belowMinStockFilter.setSelected(startBelowMinStock);

        boolean admin = session.isAdmin();
        adminPane.setVisible(admin);
        adminPane.setManaged(admin);
        ReadOnlyObjectProperty<Product> selected = table.getSelectionModel().selectedItemProperty();
        saveButton.disableProperty().bind(selected.isNull());
        activeButton.disableProperty().bind(selected.isNull());
        selected.addListener((observable, previous, product) -> showInForm(product));

        loadDictionaries();
        search();
    }

    @FXML
    private void onSearch() {
        search();
    }

    @FXML
    private void onClearFilters() {
        searchField.clear();
        categoryFilter.setValue(null);
        manufacturerFilter.setValue(null);
        belowMinStockFilter.setSelected(false);
        search();
    }

    @FXML
    private void onAdd() {
        FormInput input = readForm();
        UiTasks.run(() -> productService.add(input.toData()), product -> {
            statusLabel.setText("Dodano produkt " + product.sku() + ".");
            clearForm();
            search();
        }, root);
    }

    @FXML
    private void onSave() {
        Product product = table.getSelectionModel().getSelectedItem();
        FormInput input = readForm();
        UiTasks.run(() -> productService.update(product.id(), input.toData()), saved -> {
            statusLabel.setText("Zapisano zmiany produktu " + saved.sku() + ".");
            search();
        }, root);
    }

    @FXML
    private void onToggleActive() {
        Product product = table.getSelectionModel().getSelectedItem();
        UiTasks.run(() -> productService.setActive(product.id(), !product.active()), changed -> {
            statusLabel.setText((changed.active() ? "Aktywowano produkt " : "Dezaktywowano produkt ")
                    + changed.sku() + ".");
            search();
        }, root);
    }

    @FXML
    private void onClearForm() {
        table.getSelectionModel().clearSelection();
        clearForm();
    }

    private void search() {
        ProductFilter filter = new ProductFilter(searchField.getText(), idOf(categoryFilter.getValue()),
                idOf(manufacturerFilter.getValue()), belowMinStockFilter.isSelected());
        UiTasks.run(() -> productService.search(filter), products::setAll, root);
    }

    private void loadDictionaries() {
        UiTasks.run(() -> List.of(dictionaryService.findAll(DictionaryType.CATEGORY),
                dictionaryService.findAll(DictionaryType.MANUFACTURER)), lists -> {
            Labels.filterItems(categoryFilter, lists.get(0));
            Labels.filterItems(manufacturerFilter, lists.get(1));
            categoryBox.getItems().setAll(lists.get(0).stream().filter(DictionaryItem::active).toList());
            manufacturerBox.getItems().setAll(lists.get(1).stream().filter(DictionaryItem::active).toList());
        }, root);
    }

    private void showInForm(Product product) {
        if (product == null) {
            return;
        }
        skuField.setText(product.sku());
        nameField.setText(product.name());
        categoryBox.setValue(new DictionaryItem(product.categoryId(), product.categoryName(), true));
        manufacturerBox.setValue(new DictionaryItem(product.manufacturerId(), product.manufacturerName(), true));
        purchasePriceField.setText(Labels.money(product.purchasePrice()));
        salePriceField.setText(Labels.money(product.salePrice()));
        minStockField.setText(String.valueOf(product.minStock()));
        activeButton.setText(product.active() ? "Dezaktywuj" : "Aktywuj");
    }

    private void clearForm() {
        List.of(skuField, nameField, purchasePriceField, salePriceField).forEach(TextField::clear);
        minStockField.setText("0");
        categoryBox.setValue(null);
        manufacturerBox.setValue(null);
        activeButton.setText("Dezaktywuj");
    }

    private FormInput readForm() {
        return new FormInput(skuField.getText(), nameField.getText(), categoryBox.getValue(),
                manufacturerBox.getValue(), purchasePriceField.getText(), salePriceField.getText(),
                minStockField.getText());
    }

    private static Long idOf(DictionaryItem item) {
        return item == null ? null : item.id();
    }

    /** Form text read on the JavaFX thread; parsed later in the background task. */
    private record FormInput(String sku, String name, DictionaryItem category, DictionaryItem manufacturer,
                             String purchasePrice, String salePrice, String minStock) {

        ProductData toData() {
            return new ProductData(sku, name, idOf(category), idOf(manufacturer),
                    Inputs.price(purchasePrice, "Cena zakupu"),
                    Inputs.price(salePrice, "Cena sprzedaży"),
                    Inputs.integer(minStock, "Próg niskiego stanu"));
        }
    }
}
