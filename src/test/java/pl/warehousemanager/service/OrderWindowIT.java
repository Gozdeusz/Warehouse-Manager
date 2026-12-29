package pl.warehousemanager.service;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import pl.warehousemanager.config.InitialDataLoader;
import pl.warehousemanager.exception.AuthorizationException;
import pl.warehousemanager.exception.InsufficientStockException;
import pl.warehousemanager.exception.InvalidOrderStateException;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.CustomerData;
import pl.warehousemanager.model.DeliveryType;
import pl.warehousemanager.model.MovementFilter;
import pl.warehousemanager.model.NewOrder;
import pl.warehousemanager.model.Order;
import pl.warehousemanager.model.OrderItem;
import pl.warehousemanager.model.OrderLine;
import pl.warehousemanager.model.OrderStatus;
import pl.warehousemanager.model.Product;
import pl.warehousemanager.model.ProductFilter;
import pl.warehousemanager.repository.DictionaryRepository;
import pl.warehousemanager.repository.OrderRepository;
import pl.warehousemanager.repository.ProductRepository;
import pl.warehousemanager.repository.StockMovementRepository;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The order window: the first "+" creates an order awaiting payment and every next one adds units to it,
 * reserved at once for everyone, "−" takes one off. Only the author changes it there, and only while it awaits payment.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OrderWindowIT {

    private static final CustomerData SHIPPING =
            new CustomerData(DeliveryType.SHIPPING, "Ewa", "Zielińska", "501 202 303", "ul. Lipowa 4, Kraków");

    private final UserRepository users = new UserRepository();
    private TestDatabase database;
    private TransactionRunner transactions;
    private ProductService productService;
    private ProductService adminProducts;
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
    void loadDemoData() {
        database.recreateSchema();
        assertTrue(new InitialDataLoader(transactions, users, TestDatabase.DATA_SCRIPT)
                .loadIfEmpty(TestDatabase.ADMIN_PASSWORD, true));
        ProductRepository products = new ProductRepository();
        StockMovementRepository movements = new StockMovementRepository();
        SessionContext janSession = session("jkowalski");
        productService = new ProductService(transactions, products, new DictionaryRepository(), janSession);
        adminProducts = new ProductService(transactions, products, new DictionaryRepository(), session("admin"));
        historyService = new StockHistoryService(transactions, movements, janSession);
        jan = new OrderService(transactions, new OrderRepository(), products, movements, janSession);
        anna = new OrderService(transactions, new OrderRepository(), products, movements, session("anowak"));
    }

    @Test
    void unitsAddedInTheWindowAreReservedAtOnceForEveryone() {
        Product headphones = product("AU-002");
        Product mount = product("TV-003");

        Order order = jan.start(new CustomerData(DeliveryType.PICKUP, "Jan", "Nowak", "600100200", null),
                headphones.id(), 1);
        Order changed = jan.addItem(order.id(), mount.id(), 2);

        assertEquals("Jan Nowak", order.customerName());
        assertEquals("+48 600 100 200", order.customerPhone());
        assertEquals(OrderStatus.NEW, changed.status());
        assertEquals(headphones.availableQuantity() - 1, product("AU-002").availableQuantity());
        assertEquals(mount.availableQuantity() - 2, product("TV-003").availableQuantity());
        assertEquals(mount.physicalStock(), product("TV-003").physicalStock());
        assertEquals(headphones.salePrice().add(mount.salePrice().multiply(BigDecimal.valueOf(2))),
                changed.totalAmount());
        assertEquals(Set.of("AU-002", "TV-003"),
                jan.findItems(order.id()).stream().map(OrderItem::sku).collect(Collectors.toSet()));
    }

    @Test
    void productAddedAgainGetsMoreUnitsOnItsLine() {
        Product mount = product("TV-003");
        Order order = jan.create(pickup(line("TV-003", 1)));

        Order changed = jan.addItem(order.id(), mount.id(), 2);

        List<OrderItem> items = jan.findItems(order.id());
        assertEquals(1, items.size());
        assertEquals(3, items.get(0).quantity());
        assertEquals(mount.salePrice().multiply(BigDecimal.valueOf(3)), changed.totalAmount());
    }

    @Test
    void addingMoreThanAvailableChangesNothing() {
        Order order = jan.create(pickup(line("MA-003", 1)));
        Product vacuum = product("MA-003");
        assertEquals(1, vacuum.availableQuantity());

        assertThrows(InsufficientStockException.class, () -> jan.addItem(order.id(), vacuum.id(), 2));

        assertEquals(1, jan.findItems(order.id()).get(0).quantity());
        assertEquals(order.totalAmount(), order(order.number()).totalAmount());
        assertEquals(1, product("MA-003").availableQuantity());
    }

    @Test
    void minusMakesOneUnitAvailableAtATimeAndTheLastUnitStays() {
        Product headphones = product("AU-002");
        Product mount = product("TV-003");
        Order order = jan.create(pickup(line("AU-002", 1)));
        jan.addItem(order.id(), mount.id(), 2);

        Order changed = jan.decreaseItem(order.id(), mount.id());

        assertEquals(mount.availableQuantity() - 1, product("TV-003").availableQuantity());
        assertEquals(headphones.salePrice().add(mount.salePrice()), changed.totalAmount());

        changed = jan.decreaseItem(order.id(), mount.id());

        assertEquals(mount.availableQuantity(), product("TV-003").availableQuantity());
        assertEquals(headphones.salePrice(), changed.totalAmount());
        assertThrows(ValidationException.class, () -> jan.decreaseItem(order.id(), headphones.id()));
        assertEquals(List.of("AU-002"), jan.findItems(order.id()).stream().map(OrderItem::sku).toList());
        assertEquals(headphones.availableQuantity() - 1, product("AU-002").availableQuantity());
    }

    @Test
    void onlyTheAuthorChangesTheOrderButOthersMayStillPayIt() {
        Order order = jan.create(pickup(line("AU-002", 1)));
        long mount = product("TV-003").id();

        assertThrows(AuthorizationException.class, () -> anna.addItem(order.id(), mount, 1));
        assertThrows(AuthorizationException.class, () -> anna.save(order.id(), SHIPPING));
        assertThrows(AuthorizationException.class, () -> anna.abandon(order.id()));

        assertTrue(anna.pay(order.id()));
        assertEquals(OrderStatus.PAID, order(order.number()).status());
    }

    @Test
    void orderPaidMeanwhileIsNeitherChangedNorGivenUpFromItsWindow() {
        Order order = jan.create(pickup(line("AU-002", 1)));
        anna.pay(order.id());
        int stock = product("AU-002").physicalStock();
        long mount = product("TV-003").id();

        assertThrows(InvalidOrderStateException.class, () -> jan.addItem(order.id(), mount, 1));
        assertThrows(InvalidOrderStateException.class, () -> jan.save(order.id(), SHIPPING));
        assertThrows(InvalidOrderStateException.class, () -> jan.abandon(order.id()));

        assertEquals(OrderStatus.PAID, order(order.number()).status());
        assertEquals(stock, product("AU-002").physicalStock());
        assertEquals(1, jan.findItems(order.id()).size());
    }

    @Test
    void savingStoresChangedCustomerDetailsAfterCheckingThem() {
        Order order = jan.create(pickup(line("AU-002", 1)));

        assertThrows(ValidationException.class, () -> jan.save(order.id(),
                new CustomerData(DeliveryType.SHIPPING, "Ewa", "Zielińska", "501 202 303", " ")));
        Order saved = jan.save(order.id(), SHIPPING);

        assertEquals(DeliveryType.SHIPPING, saved.deliveryType());
        assertEquals("Ewa Zielińska", saved.customerName());
        assertEquals("+48 501 202 303", saved.customerPhone());
        assertEquals("ul. Lipowa 4, Kraków", saved.shippingAddress());
        assertEquals(OrderStatus.NEW, saved.status());
    }

    @Test
    void productDeactivatedMeanwhileMustBeRemovedBeforeSaving() {
        Product mount = product("TV-003");
        Order order = jan.create(pickup(line("AU-002", 1)));
        jan.addItem(order.id(), mount.id(), 1);
        adminProducts.setActive(mount.id(), false);

        InsufficientStockException error =
                assertThrows(InsufficientStockException.class, () -> jan.save(order.id(), SHIPPING));
        assertTrue(error.getMessage().contains("TV-003"), error.getMessage());

        jan.decreaseItem(order.id(), mount.id());
        assertEquals(DeliveryType.SHIPPING, jan.save(order.id(), SHIPPING).deliveryType());
    }

    @Test
    void abandonedOrderIsCancelledAndItsUnitsAreAvailableWithoutStockMovements() {
        Product headphones = product("AU-002");
        Product mount = product("TV-003");
        Order order = jan.create(pickup(line("AU-002", 1)));
        jan.addItem(order.id(), mount.id(), 2);
        long movementsBefore = historyService.find(MovementFilter.ALL).size();

        jan.abandon(order.id());

        assertEquals(OrderStatus.CANCELLED, order(order.number()).status());
        assertEquals(headphones.availableQuantity(), product("AU-002").availableQuantity());
        assertEquals(mount.availableQuantity(), product("TV-003").availableQuantity());
        assertEquals(headphones.physicalStock(), product("AU-002").physicalStock());
        assertEquals(movementsBefore, historyService.find(MovementFilter.ALL).size());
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
}
