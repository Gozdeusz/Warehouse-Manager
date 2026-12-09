package pl.warehousemanager.service;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import pl.warehousemanager.config.InitialDataLoader;
import pl.warehousemanager.exception.DataAccessException;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.DeliveryLine;
import pl.warehousemanager.model.MovementFilter;
import pl.warehousemanager.model.MovementType;
import pl.warehousemanager.model.Product;
import pl.warehousemanager.model.ProductFilter;
import pl.warehousemanager.model.StockMovement;
import pl.warehousemanager.model.Supplier;
import pl.warehousemanager.repository.DeliveryRepository;
import pl.warehousemanager.repository.DictionaryRepository;
import pl.warehousemanager.repository.ProductRepository;
import pl.warehousemanager.repository.StockMovementRepository;
import pl.warehousemanager.repository.SupplierRepository;
import pl.warehousemanager.repository.TransactionRunner;
import pl.warehousemanager.repository.UserRepository;
import pl.warehousemanager.testsupport.TestDatabase;

import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DeliveryIT {

    private final UserRepository users = new UserRepository();
    private final SupplierRepository suppliers = new SupplierRepository();
    private final ProductRepository products = new ProductRepository();
    private final StockMovementRepository movements = new StockMovementRepository();
    private TestDatabase database;
    private TransactionRunner transactions;
    private SessionContext session;
    private ProductService productService;
    private StockHistoryService historyService;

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
    void loadDemoDataAsEmployee() {
        database.recreateSchema();
        assertTrue(new InitialDataLoader(transactions, users).loadIfEmpty(true));
        session = new SessionContext();
        session.start(transactions.inTransaction(connection -> users.findCredentials(connection, "jkowalski"))
                .orElseThrow().user());
        productService = new ProductService(transactions, products, new DictionaryRepository(), session);
        historyService = new StockHistoryService(transactions, movements, session);
    }

    // IT-01
    @Test
    void multiLineDeliveryIncreasesStockAndRecordsMovements() throws SQLException {
        long speaker = product("AU-003").id();
        long qledTv = product("TV-002").id();

        String number = deliveryService(new DeliveryRepository()).receive(supplierId("Hurtownia RTV Antena"), List.of(
                new DeliveryLine(qledTv, 2, null),
                new DeliveryLine(speaker, 5, new BigDecimal("119.00"))));

        assertEquals("PZ/000004", number);
        assertEquals(5, product("AU-003").physicalStock());
        assertEquals(4, product("TV-002").physicalStock());
        assertEquals(new BigDecimal("129.00"), product("AU-003").purchasePrice());

        List<StockMovement> recorded = historyService.find(MovementFilter.ALL).stream()
                .filter(movement -> movement.referenceNumber().equals(number))
                .toList();
        assertEquals(Map.of("AU-003", 5, "TV-002", 2),
                recorded.stream().collect(Collectors.toMap(StockMovement::sku, StockMovement::quantityDelta)));
        recorded.forEach(movement -> {
            assertEquals(MovementType.DELIVERY, movement.type());
            assertEquals("Jan Kowalski", movement.userName());
        });
        assertEquals(4, count("SELECT COUNT(*) FROM deliveries"));
        assertEquals(12, count("SELECT COUNT(*) FROM delivery_items"));
        assertEquals(2, count("SELECT COUNT(*) FROM delivery_items WHERE unit_purchase_price IS NULL"));
    }

    // IT-02
    @Test
    void failureWhileSavingRollsBackWholeDelivery() throws SQLException {
        DeliveryRepository failingOnSecondItem = new DeliveryRepository() {
            private int items;

            @Override
            public void insertItem(Connection connection, long deliveryId, DeliveryLine line) throws SQLException {
                if (++items == 2) {
                    throw new SQLException("Simulated failure while saving the second item");
                }
                super.insertItem(connection, deliveryId, line);
            }
        };
        List<DeliveryLine> lines = List.of(
                new DeliveryLine(product("AU-003").id(), 5, null),
                new DeliveryLine(product("TV-002").id(), 2, null));

        assertThrows(DataAccessException.class,
                () -> deliveryService(failingOnSecondItem).receive(supplierId("Hurtownia RTV Antena"), lines));

        assertDemoStockUnchanged();
    }

    @Test
    void rejectsInactiveSupplierOrProduct() throws SQLException {
        DeliveryService deliveryService = deliveryService(new DeliveryRepository());
        long qledTv = product("TV-002").id();
        long fridge = product("DA-001").id();

        assertThrows(ValidationException.class, () -> deliveryService.receive(supplierId("ChłodTech"),
                List.of(new DeliveryLine(qledTv, 1, null))));
        assertThrows(ValidationException.class, () -> deliveryService.receive(supplierId("Hurtownia RTV Antena"),
                List.of(new DeliveryLine(qledTv, 1, null), new DeliveryLine(fridge, 1, null))));

        assertDemoStockUnchanged();
    }

    @Test
    void historyFiltersByProductTypeAndDateRange() throws SQLException {
        LocalDate today = databaseToday();
        long tv = product("TV-001").id();

        assertEquals(18, historyService.find(MovementFilter.ALL).size());
        assertEquals(List.of("PZ/000003", "ZAM/000002", "PZ/000001"),
                historyService.find(new MovementFilter(tv, null, null, null)).stream()
                        .map(StockMovement::referenceNumber).toList());
        assertEquals(7, historyService.find(new MovementFilter(null, MovementType.ORDER_OUT, null, null)).size());
        assertEquals(List.of("ZAM/000003"),
                historyService.find(new MovementFilter(null, MovementType.ORDER_CANCEL_IN, null, null)).stream()
                        .map(StockMovement::referenceNumber).toList());
        assertEquals(Set.of("AU-002", "TV-001", "TV-003"),
                historyService.find(new MovementFilter(null, MovementType.DELIVERY, today.minusDays(5), today)).stream()
                        .map(StockMovement::sku).collect(Collectors.toSet()));
        assertEquals(4, historyService.find(
                new MovementFilter(null, null, today.minusDays(12), today.minusDays(12))).size());
    }

    private void assertDemoStockUnchanged() throws SQLException {
        assertEquals(3, count("SELECT COUNT(*) FROM deliveries"));
        assertEquals(10, count("SELECT COUNT(*) FROM delivery_items"));
        assertEquals(18, count("SELECT COUNT(*) FROM stock_movements"));
        assertEquals(0, product("AU-003").physicalStock());
        assertEquals(2, product("TV-002").physicalStock());
    }

    private DeliveryService deliveryService(DeliveryRepository deliveries) {
        return new DeliveryService(transactions, suppliers, products, deliveries, movements, session);
    }

    private Product product(String sku) {
        return productService.search(new ProductFilter(sku, null, null)).stream()
                .filter(product -> product.sku().equals(sku))
                .findFirst()
                .orElseThrow();
    }

    private long supplierId(String name) {
        return transactions.inTransaction(suppliers::findAll).stream()
                .filter(supplier -> supplier.name().equals(name))
                .findFirst()
                .map(Supplier::id)
                .orElseThrow();
    }

    private long count(String sql) throws SQLException {
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet row = statement.executeQuery()) {
            row.next();
            return row.getLong(1);
        }
    }

    /** The demo dates come from the database clock, so the test uses the same "today". */
    private LocalDate databaseToday() throws SQLException {
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement("SELECT CURRENT_DATE");
             ResultSet row = statement.executeQuery()) {
            row.next();
            return row.getObject(1, LocalDate.class);
        }
    }
}
