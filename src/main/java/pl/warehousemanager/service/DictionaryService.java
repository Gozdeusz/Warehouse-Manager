package pl.warehousemanager.service;

import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.DictionaryItem;
import pl.warehousemanager.model.DictionaryType;
import pl.warehousemanager.repository.DictionaryRepository;
import pl.warehousemanager.repository.TransactionRunner;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** Categories and manufacturers: everyone can read them, only administrators change them. */
public class DictionaryService {

    private static final int MAX_NAME_LENGTH = 100;
    private static final String NAME_TAKEN = "Taka nazwa już istnieje.";

    private final TransactionRunner transactions;
    private final DictionaryRepository dictionaries;
    private final SessionContext session;

    public DictionaryService(TransactionRunner transactions, DictionaryRepository dictionaries,
                             SessionContext session) {
        this.transactions = transactions;
        this.dictionaries = dictionaries;
        this.session = session;
    }

    /** All items, inactive ones too. */
    public List<DictionaryItem> findAll(DictionaryType type) {
        session.requireUser();
        return transactions.inTransaction(connection -> dictionaries.findAll(connection, type));
    }

    /** Active items, to choose from in forms and filters. */
    public List<DictionaryItem> findActive(DictionaryType type) {
        return findAll(type).stream().filter(DictionaryItem::active).toList();
    }

    /** Adds an item with a unique name. */
    public DictionaryItem add(DictionaryType type, String name) {
        session.requireAdmin();
        String validName = Validation.required(name, MAX_NAME_LENGTH, "Nazwa");
        return Validation.translateDuplicate(() -> transactions.inTransaction(connection -> {
            if (dictionaries.existsByName(connection, type, validName, 0)) {
                throw new ValidationException(NAME_TAKEN);
            }
            long id = dictionaries.insert(connection, type, validName);
            return new DictionaryItem(id, validName, true);
        }), NAME_TAKEN);
    }

    /** Renames an item; the name stays unique. */
    public DictionaryItem rename(DictionaryType type, long id, String name) {
        session.requireAdmin();
        String validName = Validation.required(name, MAX_NAME_LENGTH, "Nazwa");
        return Validation.translateDuplicate(() -> transactions.inTransaction(connection -> {
            DictionaryItem item = find(connection, type, id);
            if (dictionaries.existsByName(connection, type, validName, id)) {
                throw new ValidationException(NAME_TAKEN);
            }
            dictionaries.updateName(connection, type, id, validName);
            return new DictionaryItem(id, validName, item.active());
        }), NAME_TAKEN);
    }

    /** Activates or deactivates an item; the products keep it. */
    public DictionaryItem setActive(DictionaryType type, long id, boolean active) {
        session.requireAdmin();
        return transactions.inTransaction(connection -> {
            DictionaryItem item = find(connection, type, id);
            dictionaries.updateActive(connection, type, id, active);
            return new DictionaryItem(id, item.name(), active);
        });
    }

    private DictionaryItem find(Connection connection, DictionaryType type, long id) throws SQLException {
        return dictionaries.findById(connection, type, id)
                .orElseThrow(() -> new ValidationException("Nie znaleziono pozycji. Odśwież listę."));
    }
}
