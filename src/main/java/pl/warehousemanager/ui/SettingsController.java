package pl.warehousemanager.ui;

import javafx.fxml.FXML;
import javafx.scene.control.Tab;
import pl.warehousemanager.model.DictionaryType;
import pl.warehousemanager.service.DictionaryService;

/** Administrator's settings (REQ 3.1): accounts and dictionaries, each on its own tab. */
public class SettingsController {

    @FXML
    private Tab usersTab;
    @FXML
    private Tab categoriesTab;
    @FXML
    private Tab manufacturersTab;
    @FXML
    private Tab suppliersTab;

    private final DictionaryService dictionaryService;
    private final Navigator navigator;

    public SettingsController(DictionaryService dictionaryService, Navigator navigator) {
        this.dictionaryService = dictionaryService;
        this.navigator = navigator;
    }

    @FXML
    private void initialize() {
        usersTab.setContent(navigator.load(View.USERS));
        categoriesTab.setContent(navigator.load(View.DICTIONARY,
                new DictionaryController(dictionaryService, DictionaryType.CATEGORY)));
        manufacturersTab.setContent(navigator.load(View.DICTIONARY,
                new DictionaryController(dictionaryService, DictionaryType.MANUFACTURER)));
        suppliersTab.setContent(navigator.load(View.SUPPLIERS));
    }
}
