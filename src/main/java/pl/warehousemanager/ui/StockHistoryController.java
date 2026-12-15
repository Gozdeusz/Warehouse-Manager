package pl.warehousemanager.ui;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import pl.warehousemanager.model.MovementFilter;
import pl.warehousemanager.model.MovementType;
import pl.warehousemanager.model.StockMovement;
import pl.warehousemanager.service.StockHistoryService;

import java.util.List;

/**
 * Stock movements, newest first (REQ 3.5). The type and the dates are applied with "Filtruj"; the product search narrows
 * the loaded movements with every typed letter (E-41), like in the other lists. The newest movements are shown at once,
 * the others a moment later (E-43).
 */
public class StockHistoryController {

    @FXML
    private Parent root;
    @FXML
    private TextField searchField;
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
    private TableColumn<StockMovement, Integer> deltaColumn;
    @FXML
    private TableColumn<StockMovement, String> referenceColumn;
    @FXML
    private TableColumn<StockMovement, String> userColumn;

    private final StockHistoryService historyService;
    private final ObservableList<StockMovement> movements = FXCollections.observableArrayList();
    private final ListLoader loader = new ListLoader();

    public StockHistoryController(StockHistoryService historyService) {
        this.historyService = historyService;
    }

    @FXML
    private void initialize() {
        Tables.column(dateColumn, movement -> Labels.dateTime(movement.createdAt()));
        Tables.column(skuColumn, StockMovement::sku);
        Tables.column(productColumn, StockMovement::productName);
        Tables.column(typeColumn, movement -> Labels.movementType(movement.type()));
        Tables.number(deltaColumn, StockMovement::quantityDelta, Labels::delta);
        Tables.column(referenceColumn, StockMovement::referenceNumber);
        Tables.column(userColumn, StockMovement::userName);
        FilteredList<StockMovement> shownMovements = new FilteredList<>(movements);
        Tables.rows(table, shownMovements);
        Tables.search(searchField, shownMovements, StockMovement::productName, StockMovement::sku);
        Labels.filter(typeFilter, Labels::movementType);
        Labels.filterItems(typeFilter, List.of(MovementType.values()));
        refresh();
    }

    @FXML
    private void onFilter() {
        refresh();
    }

    @FXML
    private void onClearFilters() {
        searchField.clear();
        typeFilter.setValue(null);
        fromPicker.setValue(null);
        toPicker.setValue(null);
        refresh();
    }

    private void refresh() {
        MovementFilter filter = new MovementFilter(typeFilter.getValue(), fromPicker.getValue(), toPicker.getValue());
        if (Tables.inLoadedOrder(table, searchField)) {
            loader.loadInStages(limit -> historyService.findNewest(filter, limit), movements::setAll, root);
        } else {
            loader.load(() -> historyService.find(filter), movements::setAll, root);
        }
    }
}
