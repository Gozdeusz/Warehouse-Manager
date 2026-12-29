package pl.warehousemanager.service;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import pl.warehousemanager.config.InitialDataLoader;
import pl.warehousemanager.exception.DataAccessException;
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
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A failure in the middle of an order operation rolls all of it back; repeating the operation afterwards
 * applies it exactly once.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OrderRollbackIT {

    private final UserRepository users = new UserRepository();
    private final ProductRepository products = new ProductRepository();
    private final StockMovementRepository movements = new StockMovementRepository();
    private TestDatabase database;
    private TransactionRunner transactions;
    private SessionContext session;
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
        assertTrue(new InitialDataLoader(transactions, users, TestDatabase.DATA_SCRIPT)
                .loadIfEmpty(TestDatabase.ADMIN_PASSWORD, true));
        session = new SessionContext();
        session.start(transactions.inTransaction(connection -> users.findCredentials(connection, "jkowalski"))
                .orElseThrow().user());
        productService = new ProductService(transactions, products, new DictionaryRepository(), session);
        orderService = orderService(new OrderRepository(), movements);
        historyService = new StockHistoryService(transactions, movements, session);
    }

    @Test
    void failureWhileSavingOrderLeavesNoOrderAndNoReservation() throws SQLException {
        OrderRepository failingOnSecondItem = new OrderRepository() {
            private int items;

            @Override
            public void insertItem(Connection connection, long orderId, OrderItem item) throws SQLException {
                if (++items == 2) {
                    throw new SQLException("Simulated failure while saving the second item");
                }
                super.insertItem(connection, orderId, item);
            }
        };
        NewOrder order = pickup(line("TV-003", 1), line("MA-001", 2));

        assertThrows(DataAccessException.class, () -> orderService(failingOnSecondItem, movements).create(order));

        assertEquals(8, count("SELECT COUNT(*) FROM orders"));
        assertEquals(10, count("SELECT COUNT(*) FROM order_items"));
        assertEquals(0, product("TV-003").reservedQuantity());
        assertEquals(0, product("MA-001").reservedQuantity());

        Order saved = orderService.create(order);

        assertEquals(OrderStatus.NEW, saved.status());
        assertEquals(2, orderService.findItems(saved.id()).size());
        assertEquals(1, product("TV-003").reservedQuantity());
        assertEquals(2, product("MA-001").reservedQuantity());
    }

    @Test
    void failureDuringPaymentChangesNothingAndRepeatedPaymentWorksOnce() throws SQLException {
        Order order = order("ZAM/000008");

        assertThrows(DataAccessException.class,
                () -> orderService(new OrderRepository(), failingOnSecondMovement()).pay(order.id()));

        Order unpaid = order(order.number());
        assertEquals(OrderStatus.NEW, unpaid.status());
        assertNull(unpaid.paidAt());
        assertEquals(7, product("TV-001").physicalStock());
        assertEquals(8, product("AU-002").physicalStock());
        assertEquals(List.of(), movementsOf(order.number()));

        assertTrue(orderService.pay(order.id()));

        assertEquals(5, product("TV-001").physicalStock());
        assertEquals(5, product("AU-002").physicalStock());
        assertEquals(2, movementsOf(order.number()).size());
    }

    @Test
    void failureDuringCancellationChangesNothingAndRepeatedCancellationWorksOnce() throws SQLException {
        Order order = orderService.create(pickup(line("TV-003", 1), line("MA-001", 2)));
        assertTrue(orderService.pay(order.id()));

        assertThrows(DataAccessException.class,
                () -> orderService(new OrderRepository(), failingOnSecondMovement()).cancel(order.id()));

        assertEquals(OrderStatus.PAID, order(order.number()).status());
        assertEquals(13, product("TV-003").physicalStock());
        assertEquals(8, product("MA-001").physicalStock());
        assertEquals(0, returnMovements(order.number()));

        assertTrue(orderService.cancel(order.id()));

        assertEquals(OrderStatus.CANCELLED, order(order.number()).status());
        assertEquals(14, product("TV-003").physicalStock());
        assertEquals(10, product("MA-001").physicalStock());
        assertEquals(2, returnMovements(order.number()));
    }

    private OrderService orderService(OrderRepository orders, StockMovementRepository stockMovements) {
        return new OrderService(transactions, orders, products, stockMovements, session);
    }

    private static StockMovementRepository failingOnSecondMovement() {
        return new StockMovementRepository() {
            private int inserted;

            @Override
            public void insert(Connection connection, long productId, MovementType type, int quantityDelta,
                               String referenceNumber, long createdBy) throws SQLException {
                if (++inserted == 2) {
                    throw new SQLException("Simulated failure while saving the second movement");
                }
                super.insert(connection, productId, type, quantityDelta, referenceNumber, createdBy);
            }
        };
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

    private long returnMovements(String referenceNumber) {
        return movementsOf(referenceNumber).stream()
                .filter(movement -> movement.type() == MovementType.ORDER_CANCEL_IN)
                .count();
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
