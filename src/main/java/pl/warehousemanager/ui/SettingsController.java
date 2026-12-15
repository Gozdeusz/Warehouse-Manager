package pl.warehousemanager.ui;

import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.Tab;
import pl.warehousemanager.model.DictionaryType;
import pl.warehousemanager.service.DictionaryService;

import java.util.function.Supplier;

/**
 * Administrator's settings (REQ 3.1): accounts and dictionaries, each on its own tab, loaded when it is opened for the
 * first time (E-43).
 */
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
        loadOnOpening(categoriesTab, () -> navigator.load(View.DICTIONARY,
                new DictionaryController(dictionaryService, DictionaryType.CATEGORY)));
        loadOnOpening(manufacturersTab, () -> navigator.load(View.DICTIONARY,
                new DictionaryController(dictionaryService, DictionaryType.MANUFACTURER)));
        loadOnOpening(suppliersTab, () -> navigator.load(View.SUPPLIERS));
    }

    private static void loadOnOpening(Tab tab, Supplier<Parent> view) {
        tab.setOnSelectionChanged(event -> {
            if (tab.isSelected() && tab.getContent() == null) {
                tab.setContent(view.get());
            }
        });
    }
}
