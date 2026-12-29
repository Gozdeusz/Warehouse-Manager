package pl.warehousemanager.service;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import pl.warehousemanager.config.InitialDataLoader;
import pl.warehousemanager.exception.DataAccessException;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.Delivery;
import pl.warehousemanager.model.DeliveryFilter;
import pl.warehousemanager.model.DeliveryItem;
import pl.warehousemanager.model.DeliveryLine;
import pl.warehousemanager.model.DeliveryStatus;
import pl.warehousemanager.model.MovementFilter;
import pl.warehousemanager.model.MovementType;
import pl.warehousemanager.model.Product;
import pl.warehousemanager.model.ProductFilter;
import pl.warehousemanager.model.ReceivedQuantity;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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
        assertTrue(new InitialDataLoader(transactions, users, TestDatabase.DATA_SCRIPT)
                .loadIfEmpty(TestDatabase.ADMIN_PASSWORD, true));
        session = new SessionContext();
        session.start(transactions.inTransaction(connection -> users.findCredentials(connection, "jkowalski"))
                .orElseThrow().user());
        productService = new ProductService(transactions, products, new DictionaryRepository(), session);
        historyService = new StockHistoryService(transactions, movements, session);
    }

    @Test
    void receivingMultiLineDeliveryIncreasesStockByReceivedQuantitiesAndRecordsMovements() throws SQLException {
        DeliveryService deliveryService = deliveryService(new DeliveryRepository());
        long speaker = product("AU-003").id();
        long qledTv = product("TV-002").id();
        long cable = product("TV-003").id();

        String number = deliveryService.order(supplierId("Hurtownia RTV Antena"), List.of(
                new DeliveryLine(qledTv, 2, null),
                new DeliveryLine(speaker, 5, new BigDecimal("119.00")),
                new DeliveryLine(cable, 3, null)));

        assertEquals("PZ/000004", number);
        Delivery ordered = deliveryService.find(DeliveryFilter.ALL).get(0);
        assertEquals(number, ordered.number());
        assertTrue(ordered.awaitsReceipt());
        assertNull(ordered.receivedAt());
        assertEquals(new BigDecimal("595.00"), ordered.value());
        assertEquals(0, product("AU-003").physicalStock());
        assertEquals(18, count("SELECT COUNT(*) FROM stock_movements"));

        assertEquals(number, deliveryService.receive(ordered.id(), List.of(new ReceivedQuantity(speaker, 5),
                new ReceivedQuantity(qledTv, 1), new ReceivedQuantity(cable, 0))));

        assertEquals(5, product("AU-003").physicalStock());
        assertEquals(3, product("TV-002").physicalStock());
        assertEquals(14, product("TV-003").physicalStock());
        assertEquals(new BigDecimal("129.00"), product("AU-003").purchasePrice());
        List<StockMovement> recorded = historyService.find(MovementFilter.ALL).stream()
                .filter(movement -> movement.referenceNumber().equals(number))
                .toList();
        assertEquals(Map.of("AU-003", 5, "TV-002", 1),
                recorded.stream().collect(Collectors.toMap(StockMovement::sku, StockMovement::quantityDelta)));
        recorded.forEach(movement -> {
            assertEquals(MovementType.DELIVERY, movement.type());
            assertEquals("Jan Kowalski", movement.userName());
        });
        Delivery received = deliveryService.find(DeliveryFilter.ALL).get(0);
        assertEquals(DeliveryStatus.RECEIVED, received.status());
        assertEquals("Jan Kowalski", received.receivedByName());
        assertNotNull(received.receivedAt());
        assertEquals(new BigDecimal("595.00"), received.value());
        Map<String, DeliveryItem> items = items(deliveryService, received);
        assertEquals(1, items.get("TV-002").missing());
        assertEquals(0, items.get("TV-003").receivedQuantity());
        assertEquals(3, items.get("TV-003").missing());
    }

    @Test
    void failureWhileReceivingRollsBackWholeReceipt() throws SQLException {
        DeliveryRepository failingOnSecondItem = new DeliveryRepository() {
            private int items;

            @Override
            public void receiveItem(Connection connection, long deliveryId, long productId, int quantity)
                    throws SQLException {
                if (++items == 2) {
                    throw new SQLException("Simulated failure while saving the second item");
                }
                super.receiveItem(connection, deliveryId, productId, quantity);
            }
        };
        DeliveryService deliveryService = deliveryService(failingOnSecondItem);
        long speaker = product("AU-003").id();
        long qledTv = product("TV-002").id();
        deliveryService.order(supplierId("Hurtownia RTV Antena"),
                List.of(new DeliveryLine(speaker, 5, null), new DeliveryLine(qledTv, 2, null)));
        Delivery ordered = deliveryService.find(DeliveryFilter.ALL).get(0);

        assertThrows(DataAccessException.class, () -> deliveryService.receive(ordered.id(),
                List.of(new ReceivedQuantity(speaker, 5), new ReceivedQuantity(qledTv, 2))));

        assertTrue(deliveryService.find(DeliveryFilter.ALL).get(0).awaitsReceipt());
        assertTrue(items(deliveryService, ordered).values().stream().allMatch(item -> item.receivedQuantity() == null));
        assertEquals(0, product("AU-003").physicalStock());
        assertEquals(2, product("TV-002").physicalStock());
        assertEquals(18, count("SELECT COUNT(*) FROM stock_movements"));
    }

    @Test
    void failureWhileOrderingSavesNothing() throws SQLException {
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
                () -> deliveryService(failingOnSecondItem).order(supplierId("Hurtownia RTV Antena"), lines));

        assertDemoDeliveriesUnchanged();
    }

    @Test
    void rejectsOrderFromInactiveSupplierOrOfInactiveProduct() throws SQLException {
        DeliveryService deliveryService = deliveryService(new DeliveryRepository());
        long qledTv = product("TV-002").id();
        long fridge = product("DA-001").id();

        assertThrows(ValidationException.class, () -> deliveryService.order(supplierId("ChłodTech"),
                List.of(new DeliveryLine(qledTv, 1, null))));
        assertThrows(ValidationException.class, () -> deliveryService.order(supplierId("Hurtownia RTV Antena"),
                List.of(new DeliveryLine(qledTv, 1, null), new DeliveryLine(fridge, 1, null))));

        assertDemoDeliveriesUnchanged();
    }

    @Test
    void deliveryIsReceivedOnceWithCountsWithinTheOrder() throws SQLException {
        DeliveryService deliveryService = deliveryService(new DeliveryRepository());
        long speaker = product("AU-003").id();
        deliveryService.order(supplierId("Hurtownia RTV Antena"), List.of(new DeliveryLine(speaker, 5, null)));
        long id = deliveryService.find(DeliveryFilter.ALL).get(0).id();

        assertThrows(ValidationException.class,
                () -> deliveryService.receive(id, List.of(new ReceivedQuantity(speaker, 6))));
        assertThrows(ValidationException.class,
                () -> deliveryService.receive(id, List.of(new ReceivedQuantity(speaker, 0))));
        deliveryService.receive(id, List.of(new ReceivedQuantity(speaker, 4)));
        assertThrows(ValidationException.class,
                () -> deliveryService.receive(id, List.of(new ReceivedQuantity(speaker, 1))));
        long demoDelivery = deliveryService.find(DeliveryFilter.ALL).get(1).id();
        assertThrows(ValidationException.class, () -> deliveryService.receive(demoDelivery,
                List.of(new ReceivedQuantity(product("TV-001").id(), 1))));

        assertEquals(4, product("AU-003").physicalStock());
        assertEquals(19, count("SELECT COUNT(*) FROM stock_movements"));
    }

    @Test
    void orderedGoodsCanBeReceivedAfterTheirSupplierAndProductWereDeactivated() {
        DeliveryService deliveryService = deliveryService(new DeliveryRepository());
        long supplier = supplierId("Hurtownia RTV Antena");
        long speaker = product("AU-003").id();
        deliveryService.order(supplier, List.of(new DeliveryLine(speaker, 5, null)));
        transactions.inTransaction(connection -> {
            suppliers.updateActive(connection, supplier, false);
            products.updateActive(connection, speaker, false);
            return null;
        });

        deliveryService.receive(deliveryService.find(DeliveryFilter.ALL).get(0).id(),
                List.of(new ReceivedQuantity(speaker, 5)));

        assertEquals(5, product("AU-003").physicalStock());
    }

    /** The opened history starts with the newest movements and gets the others a moment later. */
    @Test
    void newestMovementsAreBeginningOfHistory() {
        MovementFilter sold = new MovementFilter(MovementType.ORDER_OUT, null, null);

        assertEquals(historyService.find(MovementFilter.ALL).subList(0, 5),
                historyService.findNewest(MovementFilter.ALL, 5));
        assertEquals(historyService.find(sold).subList(0, 3), historyService.findNewest(sold, 3));
    }

    @Test
    void historyStartsWithNewestAndFiltersByTypeAndDateRange() throws SQLException {
        LocalDate today = databaseToday();

        assertEquals(18, historyService.find(MovementFilter.ALL).size());
        assertEquals(List.of("PZ/000003", "ZAM/000002", "PZ/000001"),
                historyService.find(MovementFilter.ALL).stream()
                        .filter(movement -> movement.sku().equals("TV-001"))
                        .map(StockMovement::referenceNumber).toList());
        assertEquals(7, historyService.find(new MovementFilter(MovementType.ORDER_OUT, null, null)).size());
        assertEquals(List.of("ZAM/000003"),
                historyService.find(new MovementFilter(MovementType.ORDER_CANCEL_IN, null, null)).stream()
                        .map(StockMovement::referenceNumber).toList());
        assertEquals(Set.of("AU-002", "TV-001", "TV-003"),
                historyService.find(new MovementFilter(MovementType.DELIVERY, today.minusDays(5), today)).stream()
                        .map(StockMovement::sku).collect(Collectors.toSet()));
        assertEquals(4, historyService.find(
                new MovementFilter(null, today.minusDays(12), today.minusDays(12))).size());
    }

    @Test
    void deliveryListShowsWaitingDeliveriesFirstThenNewestWithItems() throws SQLException {
        DeliveryService deliveryService = deliveryService(new DeliveryRepository());

        List<Delivery> demo = deliveryService.find(DeliveryFilter.ALL);
        assertEquals(List.of("PZ/000003", "PZ/000002", "PZ/000001"), numbers(demo));
        Delivery third = demo.get(0);
        assertEquals(DeliveryStatus.RECEIVED, third.status());
        assertEquals("Hurtownia RTV Antena", third.supplier().name());
        assertEquals("Jan Kowalski", third.orderedByName());
        assertEquals("Jan Kowalski", third.receivedByName());
        assertTrue(third.orderedAt().isBefore(third.receivedAt()));
        assertEquals(3, third.itemCount());
        assertEquals(new BigDecimal("2718.00"), third.value()); // AU-002 has no purchase price
        assertEquals(new BigDecimal("4823.00"), demo.get(1).value());
        assertEquals("Anna Nowak", demo.get(2).orderedByName());
        assertEquals("Jan Kowalski", demo.get(2).receivedByName());

        Map<String, DeliveryItem> items = items(deliveryService, third);
        assertEquals(Set.of("AU-002", "TV-001", "TV-003"), items.keySet());
        assertEquals(12, items.get("AU-002").orderedQuantity());
        assertEquals(10, items.get("AU-002").receivedQuantity());
        assertEquals(2, items.get("AU-002").missing());
        assertNull(items.get("AU-002").value());
        assertEquals(new BigDecimal("2378.00"), items.get("TV-001").value());

        long speaker = product("AU-003").id();
        String older = deliveryService.order(supplierId("Hurtownia AGD Domowo"),
                List.of(new DeliveryLine(speaker, 5, null)));
        String newer = deliveryService.order(supplierId("Hurtownia RTV Antena"),
                List.of(new DeliveryLine(product("TV-002").id(), 1, new BigDecimal("2099.00"))));
        List<Delivery> withOrders = deliveryService.find(DeliveryFilter.ALL);
        assertEquals(List.of(newer, older, "PZ/000003", "PZ/000002", "PZ/000001"), numbers(withOrders));
        assertEquals(1, withOrders.get(1).itemCount());
        assertNull(withOrders.get(1).value());
        assertNull(withOrders.get(1).receivedByName());

        deliveryService.receive(withOrders.get(1).id(), List.of(new ReceivedQuantity(speaker, 5)));
        assertEquals(List.of(newer, older, "PZ/000003", "PZ/000002", "PZ/000001"),
                numbers(deliveryService.find(DeliveryFilter.ALL)));
        assertEquals(List.of(newer), numbers(deliveryService.find(
                new DeliveryFilter(supplierId("Hurtownia RTV Antena"), databaseToday(), databaseToday()))));
    }

    @Test
    void deliveryListFiltersBySupplierAndDateRange() throws SQLException {
        DeliveryService deliveryService = deliveryService(new DeliveryRepository());
        LocalDate today = databaseToday();
        long appliances = supplierId("Hurtownia AGD Domowo");

        assertEquals(List.of("PZ/000002"), numbers(deliveryService.find(new DeliveryFilter(appliances, null, null))));
        assertEquals(List.of("PZ/000003", "PZ/000002"),
                numbers(deliveryService.find(new DeliveryFilter(null, today.minusDays(8), today.minusDays(3)))));
        assertEquals(List.of("PZ/000001"),
                numbers(deliveryService.find(new DeliveryFilter(null, today.minusDays(12), today.minusDays(12)))));
        assertEquals(List.of(), numbers(deliveryService.find(new DeliveryFilter(appliances, today, null))));
    }

    @Test
    void suppliersToFilterByAreThoseWhoDeliveredInactiveOnesToo() {
        DeliveryService deliveryService = deliveryService(new DeliveryRepository());
        long appliances = supplierId("Hurtownia AGD Domowo");
        transactions.inTransaction(connection -> {
            suppliers.updateActive(connection, appliances, false);
            return null;
        });

        assertEquals(List.of("Hurtownia AGD Domowo", "Hurtownia RTV Antena"),
                deliveryService.findSuppliers().stream().map(Supplier::name).toList());
    }

    private static List<String> numbers(List<Delivery> deliveries) {
        return deliveries.stream().map(Delivery::number).toList();
    }

    private static Map<String, DeliveryItem> items(DeliveryService deliveryService, Delivery delivery) {
        return deliveryService.findItems(delivery.id()).stream()
                .collect(Collectors.toMap(DeliveryItem::sku, item -> item));
    }

    private void assertDemoDeliveriesUnchanged() throws SQLException {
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
