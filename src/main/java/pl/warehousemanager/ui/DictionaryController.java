package pl.warehousemanager.ui;

import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import pl.warehousemanager.model.DictionaryItem;
import pl.warehousemanager.model.DictionaryType;
import pl.warehousemanager.service.DictionaryService;

/** List of categories or manufacturers, depending on the type given by the parent view. */
public class DictionaryController {

    @FXML
    private Parent root;
    @FXML
    private TableView<DictionaryItem> table;
    @FXML
    private TableColumn<DictionaryItem, String> nameColumn;
    @FXML
    private TableColumn<DictionaryItem, String> activeColumn;
    @FXML
    private TextField nameField;
    @FXML
    private Button renameButton;
    @FXML
    private Button activeButton;
    @FXML
    private Label statusLabel;

    private final DictionaryService dictionaryService;
    private final DictionaryType type;

    public DictionaryController(DictionaryService dictionaryService, DictionaryType type) {
        this.dictionaryService = dictionaryService;
        this.type = type;
    }

    @FXML
    private void initialize() {
        Tables.column(nameColumn, DictionaryItem::name);
        Tables.column(activeColumn, item -> Labels.yesNo(item.active()));

        ReadOnlyObjectProperty<DictionaryItem> selected = table.getSelectionModel().selectedItemProperty();
        renameButton.disableProperty().bind(selected.isNull());
        activeButton.disableProperty().bind(selected.isNull());
        selected.addListener((observable, previous, item) -> {
            if (item != null) {
                nameField.setText(item.name());
                activeButton.setText(item.active() ? "Dezaktywuj" : "Aktywuj");
            }
        });
        refresh();
    }

    @FXML
    private void onAdd() {
        String name = nameField.getText();
        UiTasks.run(() -> dictionaryService.add(type, name), item -> {
            nameField.clear();
            statusLabel.setText("Dodano: " + item.name() + ".");
            refresh();
        }, root);
    }

    @FXML
    private void onRename() {
        DictionaryItem item = table.getSelectionModel().getSelectedItem();
        String name = nameField.getText();
        UiTasks.run(() -> dictionaryService.rename(type, item.id(), name), renamed -> {
            statusLabel.setText("Zmieniono nazwę na: " + renamed.name() + ".");
            refresh();
        }, root);
    }

    @FXML
    private void onToggleActive() {
        DictionaryItem item = table.getSelectionModel().getSelectedItem();
        UiTasks.run(() -> dictionaryService.setActive(type, item.id(), !item.active()), changed -> {
            statusLabel.setText((changed.active() ? "Aktywowano: " : "Dezaktywowano: ") + changed.name() + ".");
            refresh();
        }, root);
    }

    @FXML
    private void onRefresh() {
        refresh();
    }

    private void refresh() {
        UiTasks.run(() -> dictionaryService.findAll(type), items -> Tables.replaceRows(table, items), root);
    }
}
