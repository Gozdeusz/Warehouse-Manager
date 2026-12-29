package pl.warehousemanager.service;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import pl.warehousemanager.config.InitialDataLoader;
import pl.warehousemanager.exception.DataAccessException;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.DictionaryType;
import pl.warehousemanager.model.Product;
import pl.warehousemanager.model.ProductData;
import pl.warehousemanager.model.ProductFilter;
import pl.warehousemanager.model.SupplierData;
import pl.warehousemanager.repository.DictionaryRepository;
import pl.warehousemanager.repository.ProductRepository;
import pl.warehousemanager.repository.SupplierRepository;
import pl.warehousemanager.repository.TransactionRunner;
import pl.warehousemanager.repository.UserRepository;
import pl.warehousemanager.testsupport.TestDatabase;

import java.io.IOException;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ProductCatalogIT {

    private final UserRepository users = new UserRepository();
    private final ProductRepository products = new ProductRepository();
    private final DictionaryRepository dictionaries = new DictionaryRepository();
    private TestDatabase database;
    private TransactionRunner transactions;
    private ProductService productService;
    private DictionaryService dictionaryService;
    private SupplierService supplierService;

    @BeforeAll
    void openDatabase() throws IOException, SQLException {
        database = TestDatabase.open();
        transactions = new TransactionRunner(database.dataSource());
    }

    @AfterAll
    void closeDatabase() {
        database.close();
    }

    @BeforeEach
    void loadDemoDataAsAdmin() {
        database.recreateSchema();
        assertTrue(new InitialDataLoader(transactions, users, TestDatabase.DATA_SCRIPT)
                .loadIfEmpty(TestDatabase.ADMIN_PASSWORD, true));
        SessionContext session = new SessionContext();
        session.start(transactions.inTransaction(connection -> users.findCredentials(connection, "admin"))
                .orElseThrow().user());
        productService = new ProductService(transactions, products, dictionaries, session);
        dictionaryService = new DictionaryService(transactions, dictionaries, session);
        supplierService = new SupplierService(transactions, new SupplierRepository(), session);
    }

    @Test
    void searchesNameOrSkuIgnoringCaseAndTreatsWildcardsLiterally() {
        assertEquals(Set.of("AU-002", "MA-003"), skus(new ProductFilter("BEZPRZEWODOW", null, null)));
        assertEquals(Set.of("TV-003"), skus(new ProductFilter("ŚCIENNY", null, null)));
        assertEquals(Set.of("AU-001", "AU-002", "AU-003"), skus(new ProductFilter(" au- ", null, null)));
        assertEquals(Set.of(), skus(new ProductFilter("%", null, null)));
        assertEquals(Set.of(), skus(new ProductFilter("_", null, null)));
    }

    @Test
    void filtersByCategoryAndManufacturer() {
        long audio = dictionaryId(DictionaryType.CATEGORY, "Audio");
        long visiona = dictionaryId(DictionaryType.MANUFACTURER, "Visiona");

        assertEquals(Set.of("AU-001", "AU-002", "AU-003"), skus(new ProductFilter(null, audio, null)));
        assertEquals(Set.of("TV-001", "TV-002", "TV-003"), skus(new ProductFilter(null, null, visiona)));
        assertEquals(Set.of(), skus(new ProductFilter(null, audio, visiona)));
    }

    // The filter opened from the main panel's tile shows the products the tile counts
    @Test
    void belowMinStockFilterKeepsActiveProductsWithFewerUnitsThanTheirMinimum() {
        List<Product> belowMinimum = productService.search(ProductFilter.ALL).stream()
                .filter(product -> product.active() && product.physicalStock() < product.minStock())
                .toList();
        assertEquals(2, belowMinimum.size());
        Set<String> expected = belowMinimum.stream().map(Product::sku).collect(Collectors.toSet());
        assertEquals(expected, skus(new ProductFilter(null, null, null, true)));

        Product deactivated = belowMinimum.get(0);
        productService.setActive(deactivated.id(), false);

        assertEquals(Set.of(belowMinimum.get(1).sku()), skus(new ProductFilter(null, null, null, true)));
        assertEquals(Set.of(), skus(new ProductFilter(deactivated.sku(), null, null, true)));
    }

    @Test
    void onlyValidReservationsReduceAvailableQuantity() {
        Product tv = product("TV-001");
        assertEquals(7, tv.physicalStock());
        assertEquals(2, tv.reservedQuantity());
        assertEquals(5, tv.availableQuantity());

        assertEquals(3, product("AU-002").reservedQuantity());
        Product vacuum = product("MA-003"); // its only order expired
        assertEquals(0, vacuum.reservedQuantity());
        assertEquals(2, vacuum.availableQuantity());
    }

    @Test
    void rejectsDuplicateSkuIgnoringCase() {
        ProductData duplicate = newProduct("tv-001");

        assertThrows(ValidationException.class, () -> productService.add(duplicate));
        DataAccessException error = assertThrows(DataAccessException.class,
                () -> transactions.inTransaction(connection -> products.insert(connection, duplicate)));
        assertTrue(error.isDuplicateKey());
        assertEquals(10, productService.search(ProductFilter.ALL).size());
    }

    @Test
    void newProductStartsWithZeroStockAndEditingKeepsStock() {
        Product added = productService.add(newProduct("TV-004"));
        assertEquals(0, added.physicalStock());
        assertTrue(added.active());

        Product mount = product("TV-003");
        Product edited = productService.update(mount.id(), new ProductData("TV-003", "Uchwyt ścienny obrotowy",
                mount.categoryId(), mount.manufacturerId(), new BigDecimal("69.00"), new BigDecimal("139.00"), 5));

        assertEquals("Uchwyt ścienny obrotowy", edited.name());
        assertEquals(new BigDecimal("139.00"), edited.salePrice());
        assertEquals(14, edited.physicalStock());
    }

    @Test
    void inactiveCategoryCanBeUsedOnlyAfterReactivation() {
        long largeAppliances = dictionaryId(DictionaryType.CATEGORY, "Duże AGD");
        ProductData washer = new ProductData("DA-002", "Pralka 7 kg", largeAppliances,
                dictionaryId(DictionaryType.MANUFACTURER, "Domilux"), new BigDecimal("1199.00"),
                new BigDecimal("1599.00"), 0);

        assertThrows(ValidationException.class, () -> productService.add(washer));
        dictionaryService.setActive(DictionaryType.CATEGORY, largeAppliances, true);

        assertEquals("DA-002", productService.add(washer).sku());
        assertEquals(4, dictionaryService.findActive(DictionaryType.CATEGORY).size());
    }

    @Test
    void rejectsDuplicateDictionaryAndSupplierNamesIgnoringCase() {
        assertThrows(ValidationException.class, () -> dictionaryService.add(DictionaryType.CATEGORY, "audio"));
        assertThrows(ValidationException.class, () -> dictionaryService.add(DictionaryType.MANUFACTURER, "VISIONA"));
        assertThrows(ValidationException.class,
                () -> supplierService.add(new SupplierData("hurtownia rtv antena", null, null, null)));

        assertEquals(4, dictionaryService.findAll(DictionaryType.CATEGORY).size());
        assertEquals(4, dictionaryService.findAll(DictionaryType.MANUFACTURER).size());
        assertEquals(3, supplierService.findAll().size());
    }

    @Test
    void deactivatedProductStaysInCatalogButNotInChoices() {
        productService.setActive(product("AU-003").id(), false);

        assertFalse(product("AU-003").active());
        assertTrue(productService.findActive().stream().noneMatch(p -> p.sku().equals("AU-003")));
        assertEquals(8, productService.findActive().size());
    }

    private ProductData newProduct(String sku) {
        return new ProductData(sku, "Pilot uniwersalny", dictionaryId(DictionaryType.CATEGORY, "Telewizory"),
                dictionaryId(DictionaryType.MANUFACTURER, "Visiona"), new BigDecimal("15.00"),
                new BigDecimal("24.99"), 3);
    }

    private Product product(String sku) {
        return productService.search(new ProductFilter(sku, null, null)).stream()
                .filter(product -> product.sku().equals(sku))
                .findFirst()
                .orElseThrow();
    }

    private Set<String> skus(ProductFilter filter) {
        return productService.search(filter).stream().map(Product::sku).collect(Collectors.toSet());
    }

    private long dictionaryId(DictionaryType type, String name) {
        return dictionaryService.findAll(type).stream()
                .filter(item -> item.name().equals(name))
                .findFirst()
                .orElseThrow()
                .id();
    }
}
