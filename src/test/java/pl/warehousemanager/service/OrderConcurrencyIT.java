package pl.warehousemanager.service;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import pl.warehousemanager.config.InitialDataLoader;
import pl.warehousemanager.exception.ConcurrentChangeException;
import pl.warehousemanager.exception.InsufficientStockException;
import pl.warehousemanager.exception.InvalidOrderStateException;
import pl.warehousemanager.model.DeliveryType;
import pl.warehousemanager.model.MovementFilter;
import pl.warehousemanager.model.MovementType;
import pl.warehousemanager.model.NewOrder;
import pl.warehousemanager.model.Order;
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
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Two employees changing the same data at once (TESTING 4, E-27). Each operation runs in its own thread with its
 * own pool connection, as from a second application instance. Another connection holds the row lock until both
 * operations wait for it, so they really overlap; the result must be consistent whichever gets the lock first.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class OrderConcurrencyIT {

    private static final String LOCK_PRODUCT = "SELECT id FROM products WHERE id = ? FOR UPDATE";
    private static final String LOCK_ORDER = "SELECT id FROM orders WHERE id = ? FOR UPDATE";
    private static final long WAIT_FOR_LOCK_MS = 500;
    private static final ThreadFactory DAEMON = task -> {
        Thread thread = new Thread(task);
        thread.setDaemon(true);
        return thread;
    };

    private final UserRepository users = new UserRepository();
    private final StockMovementRepository movements = new StockMovementRepository();
    private TestDatabase database;
    private TransactionRunner transactions;
    private ProductService productService;
    private StockHistoryService historyService;
    private OrderService jan;
    private OrderService anna;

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
    void loadDemoDataForTwoEmployees() {
        database.recreateSchema();
        assertTrue(new InitialDataLoader(transactions, users, TestDatabase.DATA_SCRIPT).loadIfEmpty(true));
        SessionContext janSession = session("jkowalski");
        ProductRepository products = new ProductRepository();
        productService = new ProductService(transactions, products, new DictionaryRepository(), janSession);
        historyService = new StockHistoryService(transactions, movements, janSession);
        jan = new OrderService(transactions, new OrderRepository(), products, movements, janSession);
        anna = new OrderService(transactions, new OrderRepository(), products, movements, session("anowak"));
    }

    // CON-01
    @Test
    void onlyOneOfTwoSimultaneousOrdersGetsTheLastUnit() throws Exception {
        jan.create(pickup(line("MA-003", 1)));
        Product vacuum = product("MA-003");
        assertEquals(1, vacuum.availableQuantity());
        NewOrder lastUnit = pickup(line("MA-003", 1));

        List<Outcome> results = race(LOCK_PRODUCT, vacuum.id(), () -> jan.create(lastUnit), () -> anna.create(lastUnit));

        assertEquals(1, results.stream().filter(Outcome::succeeded).count(), results.toString());
        for (Outcome result : results) {
            if (result.succeeded()) {
                assertEquals(OrderStatus.NEW, ((Order) result.value()).status());
            } else {
                assertFailedWith(InsufficientStockException.class, result);
            }
        }
        Product after = product("MA-003");
        assertEquals(2, after.physicalStock());
        assertEquals(2, after.reservedQuantity());
        assertEquals(0, after.availableQuantity());
        assertEquals(10, count("SELECT COUNT(*) FROM orders"));
    }

    // E-35: two order windows add the last unit to their orders at once
    @Test
    void onlyOneOfTwoOrderWindowsGetsTheLastUnit() throws Exception {
        Order janOrder = jan.create(pickup(line("AU-002", 1)));
        Order annaOrder = anna.create(pickup(line("TV-003", 1)));
        jan.create(pickup(line("MA-003", 1)));
        Product vacuum = product("MA-003");
        assertEquals(1, vacuum.availableQuantity());

        List<Outcome> results = race(LOCK_PRODUCT, vacuum.id(), () -> jan.addItem(janOrder.id(), vacuum.id(), 1),
                () -> anna.addItem(annaOrder.id(), vacuum.id(), 1));

        assertEquals(1, results.stream().filter(Outcome::succeeded).count(), results.toString());
        results.stream().filter(result -> !result.succeeded())
                .forEach(result -> assertFailedWith(InsufficientStockException.class, result));
        Product after = product("MA-003");
        assertEquals(2, after.physicalStock());
        assertEquals(2, after.reservedQuantity());
        assertEquals(0, after.availableQuantity());
    }

    // E-35: the author adds a unit in the order window while another employee pays the order
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void addingToAnOrderWhileItIsPaidTakesOffTheStockWhatTheOrderHolds(boolean addingFirst) throws Exception {
        Order order = jan.create(pickup(line("AU-002", 1)));
        Product headphones = product("AU-002");
        Callable<?> adding = () -> jan.addItem(order.id(), headphones.id(), 1);
        Callable<?> payment = () -> anna.pay(order.id());

        List<Outcome> results = race(LOCK_ORDER, order.id(), addingFirst ? adding : payment,
                addingFirst ? payment : adding);

        Outcome added = results.get(addingFirst ? 0 : 1);
        assertEquals(true, value(results.get(addingFirst ? 1 : 0)));
        if (!added.succeeded()) {
            assertFailedWith(InvalidOrderStateException.class, added);
        }
        int units = added.succeeded() ? 2 : 1;
        Order paid = order(order.number());
        assertEquals(OrderStatus.PAID, paid.status());
        assertEquals(headphones.salePrice().multiply(BigDecimal.valueOf(units)), paid.totalAmount());
        Product after = product("AU-002");
        assertEquals(headphones.physicalStock() - units, after.physicalStock());
        assertEquals(headphones.reservedQuantity() - 1, after.reservedQuantity());
    }

    // E-37: the author takes a unit off in the order window while another employee pays the order
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void takingAUnitOffAnOrderWhileItIsPaidTakesOffTheStockWhatTheOrderHolds(boolean minusFirst) throws Exception {
        Order order = jan.create(pickup(line("AU-002", 2)));
        Product headphones = product("AU-002");
        Callable<?> minus = () -> jan.decreaseItem(order.id(), headphones.id());
        Callable<?> payment = () -> anna.pay(order.id());

        List<Outcome> results = race(LOCK_ORDER, order.id(), minusFirst ? minus : payment, minusFirst ? payment : minus);

        Outcome decreased = results.get(minusFirst ? 0 : 1);
        assertEquals(true, value(results.get(minusFirst ? 1 : 0)));
        if (!decreased.succeeded()) {
            assertFailedWith(InvalidOrderStateException.class, decreased);
        }
        int units = decreased.succeeded() ? 1 : 2;
        Order paid = order(order.number());
        assertEquals(OrderStatus.PAID, paid.status());
        assertEquals(headphones.salePrice().multiply(BigDecimal.valueOf(units)), paid.totalAmount());
        assertEquals(headphones.physicalStock() - units, product("AU-002").physicalStock());
    }

    // CON-02 (E-26): a cancellation after the payment cancels the paid order, so it always ends cancelled
    @ParameterizedTest(name = "payment asks first: {0}")
    @ValueSource(booleans = {true, false})
    void paymentAndCancellationAtOnceEndCancelledWithStockUnchanged(boolean paymentFirst) throws Exception {
        Order order = jan.create(pickup(line("MA-001", 2)));
        Callable<?> pay = () -> anna.pay(order.id());
        Callable<?> cancel = () -> jan.cancel(order.id());

        List<Outcome> results = paymentFirst
                ? race(LOCK_ORDER, order.id(), pay, cancel)
                : race(LOCK_ORDER, order.id(), cancel, pay).reversed();

        Outcome payment = results.get(0);
        assertEquals(true, value(results.get(1)));
        assertEquals(OrderStatus.CANCELLED, order(order.number()).status());
        Product kettle = product("MA-001");
        assertEquals(10, kettle.physicalStock());
        assertEquals(0, kettle.reservedQuantity());
        List<StockMovement> recorded = movementsOf(order.number());
        if (payment.succeeded()) {
            assertEquals(true, payment.value());
            assertEquals(Set.of(MovementType.ORDER_OUT, MovementType.ORDER_CANCEL_IN),
                    recorded.stream().map(StockMovement::type).collect(Collectors.toSet()));
            assertEquals(2, recorded.size());
        } else {
            assertFailedWith(InvalidOrderStateException.class, payment);
            assertEquals(List.of(), recorded);
        }
        assertEquals(0, recorded.stream().mapToInt(StockMovement::quantityDelta).sum());
    }

    // CON-03
    @Test
    void twoSimultaneousPaymentsTakeUnitsOffStockOnce() throws Exception {
        Order order = jan.create(pickup(line("MA-001", 3)));

        List<Outcome> results = race(LOCK_ORDER, order.id(), () -> jan.pay(order.id()), () -> anna.pay(order.id()));

        List<Object> paid = List.of(value(results.get(0)), value(results.get(1)));
        assertTrue(paid.contains(true) && paid.contains(false), paid.toString());
        assertEquals(OrderStatus.PAID, order(order.number()).status());
        assertEquals(7, product("MA-001").physicalStock());
        List<StockMovement> recorded = movementsOf(order.number());
        assertEquals(1, recorded.size());
        assertEquals(-3, recorded.getFirst().quantityDelta());
    }

    // CON-04 (E-24): the payment asks for the order row first, the order that deadlocked before the fix
    @Test
    void paymentWhileReservationsExpireIsRejectedWithoutDeadlock() throws Exception {
        Order order = order("ZAM/000008");
        endReservation(order.number());

        List<Outcome> results = race(LOCK_ORDER, order.id(), () -> anna.pay(order.id()), () -> jan.find(null));

        assertFailedWith(InvalidOrderStateException.class, results.get(0));
        @SuppressWarnings("unchecked")
        List<Order> list = (List<Order>) value(results.get(1));
        assertEquals(OrderStatus.EXPIRED, list.stream()
                .filter(listed -> listed.id() == order.id())
                .findFirst().orElseThrow().status());
        assertEquals(OrderStatus.EXPIRED, order(order.number()).status());
        assertEquals(7, product("TV-001").physicalStock());
        assertEquals(0, product("TV-001").reservedQuantity());
        assertEquals(8, product("AU-002").physicalStock());
        assertEquals(List.of(), movementsOf(order.number()));
    }

    // CON-05
    @Test
    void twoSimultaneousCancellationsReturnUnitsOnce() throws Exception {
        Order paid = order("ZAM/000006");

        List<Outcome> results = race(LOCK_ORDER, paid.id(), () -> jan.cancel(paid.id()), () -> anna.cancel(paid.id()));

        List<Object> cancelled = List.of(value(results.get(0)), value(results.get(1)));
        assertTrue(cancelled.contains(true) && cancelled.contains(false), cancelled.toString());
        assertEquals(OrderStatus.CANCELLED, order(paid.number()).status());
        assertEquals(3, product("TV-002").physicalStock());
        assertEquals(1, returnMovements(paid.number()));
    }

    // CON-05
    @ParameterizedTest(name = "cancellation asks first: {0}")
    @ValueSource(booleans = {true, false})
    void cancellationAndShippingAtOnceLeaveOneConsistentResult(boolean cancellationFirst) throws Exception {
        Order paid = order("ZAM/000006");
        Callable<?> cancel = () -> jan.cancel(paid.id());
        Callable<?> ship = () -> anna.markShipped(paid.id());

        List<Outcome> results = cancellationFirst
                ? race(LOCK_ORDER, paid.id(), cancel, ship)
                : race(LOCK_ORDER, paid.id(), ship, cancel);

        assertEquals(1, results.stream().filter(Outcome::succeeded).count(), results.toString());
        for (Outcome result : results) {
            if (result.succeeded()) {
                assertEquals(true, result.value());
            } else {
                assertFailedWith(InvalidOrderStateException.class, result);
            }
        }
        if (order(paid.number()).status() == OrderStatus.CANCELLED) {
            assertEquals(3, product("TV-002").physicalStock());
            assertEquals(1, returnMovements(paid.number()));
        } else {
            assertEquals(OrderStatus.SHIPPED, order(paid.number()).status());
            assertEquals(2, product("TV-002").physicalStock());
            assertEquals(0, returnMovements(paid.number()));
        }
    }

    // E-25
    @Test
    void lockConflictEndsWithReadableMessageAndSavesNothing() throws Exception {
        long tv = product("TV-001").id();
        long vacuum = product("MA-003").id();
        NewOrder order = pickup(new OrderLine(tv, 1), new OrderLine(vacuum, 1));
        ExecutorService thread = Executors.newSingleThreadExecutor(DAEMON);
        try (Connection other = database.connect()) {
            other.setAutoCommit(false);
            // More changes than the order being created, so InnoDB rolls back the order when they deadlock.
            execute(other, "UPDATE products SET min_stock = min_stock + 1 WHERE sku IN ('AU-001', 'AU-002', 'AU-003')");
            lock(other, LOCK_PRODUCT, vacuum);
            Future<Outcome> creating = thread.submit(() -> run(() -> jan.create(order)));
            Thread.sleep(WAIT_FOR_LOCK_MS); // the order holds TV-001 and waits for MA-003
            lock(other, LOCK_PRODUCT, tv);
            Outcome result = creating.get(30, TimeUnit.SECONDS);
            other.rollback();

            assertFailedWith(ConcurrentChangeException.class, result);
        } finally {
            thread.shutdownNow();
        }
        assertEquals(8, count("SELECT COUNT(*) FROM orders"));
        assertEquals(2, product("TV-001").reservedQuantity());
        assertEquals(0, product("MA-003").reservedQuantity());
    }

    /**
     * Runs both operations in separate threads while another connection holds the row lock: the first one starts
     * waiting for it, then the second one, then the lock is released. MySQL usually grants it in that order,
     * so a test whose result depends on the winner runs in both orders.
     */
    private List<Outcome> race(String lockSql, long rowId, Callable<?> first, Callable<?> second) throws Exception {
        ExecutorService threads = Executors.newFixedThreadPool(2, DAEMON);
        try (Connection blocker = database.connect()) {
            blocker.setAutoCommit(false);
            lock(blocker, lockSql, rowId);
            Future<Outcome> firstResult = threads.submit(() -> run(first));
            Thread.sleep(WAIT_FOR_LOCK_MS);
            Future<Outcome> secondResult = threads.submit(() -> run(second));
            Thread.sleep(WAIT_FOR_LOCK_MS);
            blocker.commit();
            return List.of(firstResult.get(30, TimeUnit.SECONDS), secondResult.get(30, TimeUnit.SECONDS));
        } finally {
            threads.shutdownNow();
        }
    }

    /** What one operation returned or threw. */
    private record Outcome(Object value, Exception error) {

        boolean succeeded() {
            return error == null;
        }
    }

    private static Outcome run(Callable<?> operation) {
        try {
            return new Outcome(operation.call(), null);
        } catch (Exception e) {
            return new Outcome(null, e);
        }
    }

    private static Object value(Outcome outcome) {
        if (!outcome.succeeded()) {
            fail("The operation failed", outcome.error());
        }
        return outcome.value();
    }

    private static void assertFailedWith(Class<? extends Exception> type, Outcome outcome) {
        if (!type.isInstance(outcome.error())) {
            fail("Expected " + type.getSimpleName() + ", got " + outcome, outcome.error());
        }
    }

    private SessionContext session(String username) {
        SessionContext session = new SessionContext();
        session.start(transactions.inTransaction(connection -> users.findCredentials(connection, username))
                .orElseThrow().user());
        return session;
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
        return jan.find(null).stream()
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

    private void endReservation(String orderNumber) throws SQLException {
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE orders SET reserved_until = NOW() - INTERVAL 1 MINUTE WHERE order_number = ?")) {
            statement.setString(1, orderNumber);
            assertEquals(1, statement.executeUpdate());
        }
    }

    private static void lock(Connection connection, String lockSql, long rowId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(lockSql)) {
            statement.setLong(1, rowId);
            statement.executeQuery().close();
        }
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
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
