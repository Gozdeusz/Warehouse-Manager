package pl.warehousemanager.ui;

import javafx.fxml.FXML;
import javafx.scene.control.Tab;
import pl.warehousemanager.model.DictionaryType;
import pl.warehousemanager.service.DictionaryService;

/** Administrator's dictionaries: one shared view for categories and manufacturers, a separate one for suppliers. */
public class DictionariesController {

    @FXML
    private Tab categoriesTab;
    @FXML
    private Tab manufacturersTab;
    @FXML
    private Tab suppliersTab;

    private final DictionaryService dictionaryService;
    private final Navigator navigator;

    public DictionariesController(DictionaryService dictionaryService, Navigator navigator) {
        this.dictionaryService = dictionaryService;
        this.navigator = navigator;
    }

    @FXML
    private void initialize() {
        categoriesTab.setContent(navigator.load(View.DICTIONARY,
                new DictionaryController(dictionaryService, DictionaryType.CATEGORY)));
        manufacturersTab.setContent(navigator.load(View.DICTIONARY,
                new DictionaryController(dictionaryService, DictionaryType.MANUFACTURER)));
        suppliersTab.setContent(navigator.load(View.SUPPLIERS));
    }
}
