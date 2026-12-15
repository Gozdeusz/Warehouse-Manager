package pl.warehousemanager.service;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import pl.warehousemanager.config.InitialDataLoader;
import pl.warehousemanager.exception.InsufficientStockException;
import pl.warehousemanager.exception.InvalidOrderStateException;
import pl.warehousemanager.model.DeliveryType;
import pl.warehousemanager.model.MovementFilter;
import pl.warehousemanager.model.MovementType;
import pl.warehousemanager.model.NewOrder;
import pl.warehousemanager.model.Order;
import pl.warehousemanager.model.OrderItem;
import pl.warehousemanager.model.OrderLine;
import pl.warehousemanager.model.OrderStatus;
import pl.warehousemanager.model.Product;
import pl.warehousemanager.model.ProductFilter;
import pl.warehousemanager.model.StockMovement;
import pl.warehousemanager.repository.DictionaryRepository;
import pl.warehousemanager.repository.OrderRepository;
import pl.warehousemanager.repository.ProductRepository;
import pl.warehousemanager.repository.StockMovementRepository;
import pl.warehousemanager.repository.TransactionRunner;
import pl.warehousemanager.repository.UserRepository;
import pl.warehousemanager.testsupport.TestDatabase;

import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Orders and reservations on the demo data (TESTING IT-04 to IT-12). */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OrderIT {

    private final UserRepository users = new UserRepository();
    private final StockMovementRepository movements = new StockMovementRepository();
    private TestDatabase database;
    private TransactionRunner transactions;
    private ProductService productService;
    private OrderService orderService;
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
        assertTrue(new InitialDataLoader(transactions, users, TestDatabase.DATA_SCRIPT).loadIfEmpty(true));
        SessionContext session = new SessionContext();
        session.start(transactions.inTransaction(connection -> users.findCredentials(connection, "jkowalski"))
                .orElseThrow().user());
        ProductRepository products = new ProductRepository();
        productService = new ProductService(transactions, products, new DictionaryRepository(), session);
        orderService = new OrderService(transactions, new OrderRepository(), products, movements, session);
        historyService = new StockHistoryService(transactions, movements, session);
    }

    // IT-04
    @Test
    void newOrderReservesUnitsWithoutChangingStock() {
        Order order = orderService.create(pickup(line("MA-001", 3)));

        assertEquals("ZAM/000009", order.number());
        assertEquals(OrderStatus.NEW, order.status());
        assertEquals(new BigDecimal("357.00"), order.totalAmount());
        assertEquals("Jan Kowalski", order.createdByName());
        assertEquals(Duration.ofHours(24), Duration.between(order.createdAt(), order.reservedUntil()));
        assertEquals(List.of(new OrderItem(product("MA-001").id(), "MA-001", "Czajnik elektryczny 1,7 l", 3,
                new BigDecimal("119.00"))), orderService.findItems(order.id()));
        Product kettle = product("MA-001");
        assertEquals(10, kettle.physicalStock());
        assertEquals(3, kettle.reservedQuantity());
        assertEquals(7, kettle.availableQuantity());
    }

    // IT-05
    @Test
    void orderAboveAvailableQuantityIsRejectedWhole() throws SQLException {
        InsufficientStockException error = assertThrows(InsufficientStockException.class,
                () -> orderService.create(pickup(line("MA-001", 1), line("TV-001", 6))));

        assertTrue(error.getMessage().contains("TV-001") && error.getMessage().contains("dostępne 5"),
                error.getMessage());
        assertEquals(8, count("SELECT COUNT(*) FROM orders"));
        assertEquals(10, count("SELECT COUNT(*) FROM order_items"));
        assertEquals(0, product("MA-001").reservedQuantity());
    }

    // IT-06
    @Test
    void paymentTakesUnitsOffStockAndRecordsMovement() {
        Order order = orderService.create(pickup(line("MA-001", 3)));

        assertTrue(orderService.pay(order.id()));

        Order paid = order(order.number());
        assertEquals(OrderStatus.PAID, paid.status());
        assertNotNull(paid.paidAt());
        Product kettle = product("MA-001");
        assertEquals(7, kettle.physicalStock());
        assertEquals(0, kettle.reservedQuantity());
        StockMovement movement = movementsOf(order.number()).getFirst();
        assertEquals(MovementType.ORDER_OUT, movement.type());
        assertEquals(-3, movement.quantityDelta());
        assertEquals("Jan Kowalski", movement.userName());
    }

    // IT-07
    @Test
    void secondPaymentChangesNothing() {
        Order order = orderService.create(pickup(line("MA-001", 3)));
        assertTrue(orderService.pay(order.id()));

        assertFalse(orderService.pay(order.id()));

        assertEquals(7, product("MA-001").physicalStock());
        assertEquals(1, movementsOf(order.number()).size());
    }

    // IT-08
    @Test
    void expiredReservationReleasesUnitsAndBlocksPayment() throws SQLException {
        Order first = orderService.create(pickup(line("MA-003", 2)));
        assertThrows(InsufficientStockException.class, () -> orderService.create(pickup(line("MA-003", 1))));

        endReservation(first.number());
        Order second = orderService.create(pickup(line("MA-003", 2)));

        assertEquals("ZAM/000010", second.number());
        assertThrows(InvalidOrderStateException.class, () -> orderService.pay(first.id()));
        assertEquals(OrderStatus.EXPIRED, order(first.number()).status());
        assertEquals(2, product("MA-003").physicalStock());
        assertEquals(2, product("MA-003").reservedQuantity());
    }

    // IT-09
    @Test
    void cancellingNewOrderReleasesReservation() {
        Order order = orderService.create(pickup(line("MA-001", 3)));

        assertTrue(orderService.cancel(order.id()));

        assertEquals(OrderStatus.CANCELLED, order(order.number()).status());
        Product kettle = product("MA-001");
        assertEquals(10, kettle.physicalStock());
        assertEquals(0, kettle.reservedQuantity());
        assertEquals(List.of(), movementsOf(order.number()));
    }

    // IT-10
    @Test
    void cancellingPaidOrderReturnsUnitsOnce() {
        Order paid = order("ZAM/000006");

        assertTrue(orderService.cancel(paid.id()));
        assertFalse(orderService.cancel(paid.id()));

        assertEquals(OrderStatus.CANCELLED, order("ZAM/000006").status());
        assertEquals(3, product("TV-002").physicalStock());
        List<StockMovement> returned = movementsOf("ZAM/000006").stream()
                .filter(movement -> movement.type() == MovementType.ORDER_CANCEL_IN)
                .toList();
        assertEquals(1, returned.size());
        assertEquals(1, returned.getFirst().quantityDelta());
        assertEquals("Jan Kowalski", returned.getFirst().userName());
    }

    // IT-11
    @Test
    void shippedCompletedOrExpiredOrderCannotBeCancelled() throws SQLException {
        for (String number : List.of("ZAM/000005", "ZAM/000001", "ZAM/000004")) {
            Order order = order(number);
            assertThrows(InvalidOrderStateException.class, () -> orderService.cancel(order.id()), number);
            assertEquals(order.status(), order(number).status());
        }
        assertEquals(18, count("SELECT COUNT(*) FROM stock_movements"));
    }

    // IT-12
    @Test
    void catalogPriceChangeDoesNotChangeSavedOrder() throws SQLException {
        Order order = orderService.create(pickup(line("MA-001", 2)));

        execute("UPDATE products SET sale_price = 149.00 WHERE sku = 'MA-001'");
        assertTrue(orderService.pay(order.id()));

        assertEquals(new BigDecimal("238.00"), order(order.number()).totalAmount());
        assertEquals(new BigDecimal("119.00"), orderService.findItems(order.id()).getFirst().unitPrice());
    }

    @Test
    void shippingOrderIsShippedThenCompleted() {
        long id = order("ZAM/000006").id();

        assertThrows(InvalidOrderStateException.class, () -> orderService.markCompleted(id));
        assertTrue(orderService.markShipped(id));
        assertFalse(orderService.markShipped(id));
        assertTrue(orderService.markCompleted(id));

        Order completed = order("ZAM/000006");
        assertEquals(OrderStatus.COMPLETED, completed.status());
        assertNotNull(completed.completedAt());
    }

    @Test
    void pickupOrderIsCompletedWithoutShipping() {
        long id = order("ZAM/000007").id();

        assertThrows(InvalidOrderStateException.class, () -> orderService.markShipped(id));
        assertTrue(orderService.markCompleted(id));

        assertEquals(OrderStatus.COMPLETED, order("ZAM/000007").status());
    }

    @Test
    void loadingOrderListEndsOverdueReservations() throws SQLException {
        endReservation("ZAM/000008");

        assertEquals(List.of(), orderService.find(OrderStatus.NEW));

        assertEquals(OrderStatus.EXPIRED, order("ZAM/000008").status());
        assertEquals(0, product("TV-001").reservedQuantity());
    }

    /** An opened order list starts with the newest orders and gets the others a moment later (E-43). */
    @Test
    void newestOrdersAreBeginningOfList() {
        List<Order> all = orderService.find(null);

        assertEquals(all.subList(0, 3), orderService.findNewest(null, 3));
        assertEquals(all, orderService.findNewest(null, 30));
        assertEquals(List.of(order("ZAM/000002")), orderService.findNewest(OrderStatus.COMPLETED, 1));
    }

    private OrderLine line(String sku, int quantity) {
        return new OrderLine(product(sku).id(), quantity);
    }

    private static NewOrder pickup(OrderLine... lines) {
        return new NewOrder(DeliveryType.PICKUP, "Klient Testowy", "+48 000 000 399", null, List.of(lines));
    }

    private Product product(String sku) {
        return productService.search(new ProductFilter(sku, null, null)).stream()
                .filter(product -> product.sku().equals(sku))
                .findFirst()
                .orElseThrow();
    }

    private Order order(String number) {
        return orderService.find(null).stream()
                .filter(order -> order.number().equals(number))
                .findFirst()
                .orElseThrow();
    }

    private List<StockMovement> movementsOf(String referenceNumber) {
        return historyService.find(MovementFilter.ALL).stream()
                .filter(movement -> movement.referenceNumber().equals(referenceNumber))
                .toList();
    }

    /** Moves the reservation end into the past, as if 24 hours had passed. */
    private void endReservation(String orderNumber) throws SQLException {
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE orders SET reserved_until = NOW() - INTERVAL 1 MINUTE WHERE order_number = ?")) {
            statement.setString(1, orderNumber);
            assertEquals(1, statement.executeUpdate());
        }
    }

    private void execute(String sql) throws SQLException {
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.executeUpdate();
        }
    }

    private long count(String sql) throws SQLException {
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet row = statement.executeQuery()) {
            row.next();
            return row.getLong(1);
        }
    }
}
