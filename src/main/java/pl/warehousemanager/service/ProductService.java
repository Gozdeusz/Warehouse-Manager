package pl.warehousemanager.service;

import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.DictionaryItem;
import pl.warehousemanager.model.DictionaryType;
import pl.warehousemanager.model.Product;
import pl.warehousemanager.model.ProductData;
import pl.warehousemanager.model.ProductFilter;
import pl.warehousemanager.repository.DictionaryRepository;
import pl.warehousemanager.repository.ProductRepository;
import pl.warehousemanager.repository.TransactionRunner;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** Product catalog: everyone browses it, only administrators edit it. Stock changes only by deliveries. */
public class ProductService {

    private static final String SKU_TAKEN = "Produkt o tym SKU już istnieje.";

    private final TransactionRunner transactions;
    private final ProductRepository products;
    private final DictionaryRepository dictionaries;
    private final SessionContext session;

    public ProductService(TransactionRunner transactions, ProductRepository products, DictionaryRepository dictionaries,
                          SessionContext session) {
        this.transactions = transactions;
        this.products = products;
        this.dictionaries = dictionaries;
        this.session = session;
    }

    /** Products matching the filter. */
    public List<Product> search(ProductFilter filter) {
        session.requireUser();
        return transactions.inTransaction(connection -> products.search(connection, filter));
    }

    /** Active products, e.g. to add to an order or a delivery. */
    public List<Product> findActive() {
        return search(ProductFilter.ALL).stream().filter(Product::active).toList();
    }

    /** Adds a product with a unique SKU and no stock. */
    public Product add(ProductData data) {
        session.requireAdmin();
        ProductData valid = validate(data);
        return Validation.translateDuplicate(() -> transactions.inTransaction(connection -> {
            checkDictionaries(connection, valid);
            if (products.existsBySku(connection, valid.sku(), 0)) {
                throw new ValidationException(SKU_TAKEN);
            }
            long id = products.insert(connection, valid);
            return find(connection, id);
        }), SKU_TAKEN);
    }

    /** Saves a product's details; its stock changes only with orders and deliveries. */
    public Product update(long id, ProductData data) {
        session.requireAdmin();
        ProductData valid = validate(data);
        return Validation.translateDuplicate(() -> transactions.inTransaction(connection -> {
            find(connection, id);
            checkDictionaries(connection, valid);
            if (products.existsBySku(connection, valid.sku(), id)) {
                throw new ValidationException(SKU_TAKEN);
            }
            products.update(connection, id, valid);
            return find(connection, id);
        }), SKU_TAKEN);
    }

    /** Activates or deactivates a product. */
    public Product setActive(long id, boolean active) {
        session.requireAdmin();
        return transactions.inTransaction(connection -> {
            find(connection, id);
            products.updateActive(connection, id, active);
            return find(connection, id);
        });
    }

    private Product find(Connection connection, long id) throws SQLException {
        return products.findById(connection, id)
                .orElseThrow(() -> new ValidationException("Nie znaleziono produktu. Odśwież listę."));
    }

    private void checkDictionaries(Connection connection, ProductData data) throws SQLException {
        if (!isActive(connection, DictionaryType.CATEGORY, data.categoryId())) {
            throw new ValidationException("Wybrana kategoria jest nieaktywna lub nie istnieje.");
        }
        if (!isActive(connection, DictionaryType.MANUFACTURER, data.manufacturerId())) {
            throw new ValidationException("Wybrany producent jest nieaktywny lub nie istnieje.");
        }
    }

    private boolean isActive(Connection connection, DictionaryType type, long id) throws SQLException {
        return dictionaries.findById(connection, type, id).map(DictionaryItem::active).orElse(false);
    }

    private static ProductData validate(ProductData data) {
        String sku = Validation.required(data.sku(), 50, "SKU");
        if (sku.chars().anyMatch(Character::isWhitespace)) {
            throw new ValidationException("SKU nie może zawierać spacji.");
        }
        String name = Validation.required(data.name(), 200, "Nazwa");
        if (data.categoryId() == null) {
            throw new ValidationException("Wybierz kategorię.");
        }
        if (data.manufacturerId() == null) {
            throw new ValidationException("Wybierz producenta.");
        }
        Validation.requirePrice(data.purchasePrice(), "Cena zakupu");
        Validation.requirePrice(data.salePrice(), "Cena sprzedaży");
        if (data.minStock() < 0) {
            throw new ValidationException("Próg niskiego stanu nie może być ujemny.");
        }
        return new ProductData(sku, name, data.categoryId(), data.manufacturerId(), data.purchasePrice(),
                data.salePrice(), data.minStock());
    }
}
