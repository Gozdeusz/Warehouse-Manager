package pl.warehousemanager.ui;

import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import pl.warehousemanager.model.MovementFilter;
import pl.warehousemanager.model.MovementType;
import pl.warehousemanager.model.Product;
import pl.warehousemanager.model.ProductFilter;
import pl.warehousemanager.model.StockMovement;
import pl.warehousemanager.service.ProductService;
import pl.warehousemanager.service.StockHistoryService;

public class StockHistoryController {

    @FXML
    private Parent root;
    @FXML
    private ComboBox<Product> productFilter;
    @FXML
    private ComboBox<MovementType> typeFilter;
    @FXML
    private DatePicker fromPicker;
    @FXML
    private DatePicker toPicker;
    @FXML
    private TableView<StockMovement> table;
    @FXML
    private TableColumn<StockMovement, String> dateColumn;
    @FXML
    private TableColumn<StockMovement, String> skuColumn;
    @FXML
    private TableColumn<StockMovement, String> productColumn;
    @FXML
    private TableColumn<StockMovement, String> typeColumn;
    @FXML
    private TableColumn<StockMovement, String> deltaColumn;
    @FXML
    private TableColumn<StockMovement, String> referenceColumn;
    @FXML
    private TableColumn<StockMovement, String> userColumn;

    private final StockHistoryService historyService;
    private final ProductService productService;

    public StockHistoryController(StockHistoryService historyService, ProductService productService) {
        this.historyService = historyService;
        this.productService = productService;
    }

    @FXML
    private void initialize() {
        Tables.column(dateColumn, movement -> Labels.dateTime(movement.createdAt()));
        Tables.column(skuColumn, StockMovement::sku);
        Tables.column(productColumn, StockMovement::productName);
        Tables.column(typeColumn, movement -> Labels.movementType(movement.type()));
        Tables.column(deltaColumn, movement -> Labels.delta(movement.quantityDelta()));
        Tables.column(referenceColumn, StockMovement::referenceNumber);
        Tables.column(userColumn, StockMovement::userName);
        productFilter.setConverter(Labels.converter(Labels::product));
        typeFilter.setConverter(Labels.converter(Labels::movementType));
        typeFilter.getItems().setAll(MovementType.values());

        UiTasks.run(() -> productService.search(ProductFilter.ALL),
                products -> productFilter.getItems().setAll(products), root);
        refresh();
    }

    @FXML
    private void onFilter() {
        refresh();
    }

    @FXML
    private void onClearFilters() {
        productFilter.setValue(null);
        typeFilter.setValue(null);
        fromPicker.setValue(null);
        toPicker.setValue(null);
        refresh();
    }

    private void refresh() {
        Product product = productFilter.getValue();
        MovementFilter filter = new MovementFilter(product == null ? null : product.id(), typeFilter.getValue(),
                fromPicker.getValue(), toPicker.getValue());
        UiTasks.run(() -> historyService.find(filter), movements -> table.getItems().setAll(movements), root);
    }
}
