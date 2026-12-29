package pl.warehousemanager.service;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import pl.warehousemanager.config.InitialDataLoader;
import pl.warehousemanager.model.DailyOrders;
import pl.warehousemanager.model.DailyRevenue;
import pl.warehousemanager.model.DashboardSummary;
import pl.warehousemanager.model.Order;
import pl.warehousemanager.model.OrderStatus;
import pl.warehousemanager.model.Product;
import pl.warehousemanager.model.StockMovement;
import pl.warehousemanager.repository.OrderRepository;
import pl.warehousemanager.repository.ProductRepository;
import pl.warehousemanager.repository.StatisticsRepository;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Main panel and statistics on the demo data; dates are counted from the database's today. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class StatisticsIT {

    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final UserRepository users = new UserRepository();
    private TestDatabase database;
    private TransactionRunner transactions;
    private StatisticsService statisticsService;
    private OrderService orderService;
    private LocalDate today;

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
    void loadDemoDataAsEmployee() throws SQLException {
        database.recreateSchema();
        assertTrue(new InitialDataLoader(transactions, users, TestDatabase.DATA_SCRIPT)
                .loadIfEmpty(TestDatabase.ADMIN_PASSWORD, true));
        SessionContext session = new SessionContext();
        session.start(transactions.inTransaction(connection -> users.findCredentials(connection, "jkowalski"))
                .orElseThrow().user());
        ProductRepository products = new ProductRepository();
        OrderRepository orders = new OrderRepository();
        StockMovementRepository movements = new StockMovementRepository();
        statisticsService = new StatisticsService(transactions, new StatisticsRepository(), products, orders,
                movements, session);
        orderService = new OrderService(transactions, orders, products, movements, session);
        today = databaseToday();
    }

    @Test
    void dashboardShowsDemoFigures() {
        DashboardSummary summary = statisticsService.dashboard();

        assertEquals(9, summary.activeProducts());
        assertEquals(2, summary.productsBelowMinStock()); // TV-002 and MA-003: 2 units, minimum 3
        assertEquals(1, summary.ordersAwaitingPayment());
        assertEquals(ZERO, summary.revenueToday());
        assertEquals(List.of("ZAM/000008", "ZAM/000007", "ZAM/000006", "ZAM/000005", "ZAM/000004"),
                summary.recentOrders().stream().map(Order::number).toList());
        List<LocalDateTime> times = summary.recentMovements().stream().map(StockMovement::createdAt).toList();
        assertEquals(5, times.size());
        assertEquals(times.stream().sorted(Comparator.reverseOrder()).toList(), times);
        assertEquals("ZAM/000007", summary.recentMovements().getFirst().referenceNumber());
    }

    @Test
    void dashboardEndsOverdueReservationBeforeCounting() throws SQLException {
        execute("UPDATE orders SET reserved_until = NOW() - INTERVAL 1 MINUTE WHERE order_number = 'ZAM/000008'");

        DashboardSummary summary = statisticsService.dashboard();

        assertEquals(0, summary.ordersAwaitingPayment());
        assertEquals(OrderStatus.EXPIRED, summary.recentOrders().getFirst().status());
    }

    @Test
    void dailyRevenueCountsOnlyCompletedOrders() throws SQLException {
        // completion dates on NEW, PAID, SHIPPED, CANCELLED and EXPIRED orders must not count
        execute("UPDATE orders SET completed_at = NOW() WHERE status <> 'COMPLETED'");

        List<DailyRevenue> revenue = statisticsService.revenuePerDay(today.minusDays(7), today);

        assertEquals(8, revenue.size());
        assertEquals(new BigDecimal("238.00"), amountOn(revenue, today.minusDays(7)));
        assertEquals(new BigDecimal("1878.00"), amountOn(revenue, today.minusDays(4)));
        assertEquals(new BigDecimal("2116.00"),
                revenue.stream().map(DailyRevenue::amount).reduce(BigDecimal.ZERO, BigDecimal::add));
        assertEquals(ZERO, amountOn(revenue, today));
        assertEquals(ZERO, statisticsService.dashboard().revenueToday());
    }

    @Test
    void orderCompletedTodayIsTodaysRevenue() {
        Order shipped = orderService.find(OrderStatus.SHIPPED).getFirst();
        assertTrue(orderService.markCompleted(shipped.id()));

        assertEquals(new BigDecimal("598.00"), statisticsService.dashboard().revenueToday());
        assertEquals(new BigDecimal("598.00"), amountOn(statisticsService.revenuePerDay(today, today), today));
    }

    @Test
    void ordersPerDayCountEveryStatusByCreationDateAndDelivery() {
        assertEquals(List.of(
                new DailyOrders(today.minusDays(7), 1, 0),
                new DailyOrders(today.minusDays(6), 0, 1),
                new DailyOrders(today.minusDays(5), 1, 0), // cancelled
                new DailyOrders(today.minusDays(4), 0, 0),
                new DailyOrders(today.minusDays(3), 1, 0), // expired
                new DailyOrders(today.minusDays(2), 0, 1),
                new DailyOrders(today.minusDays(1), 1, 1)),
                statisticsService.ordersPerDay(today.minusDays(7), today.minusDays(1)));
        assertEquals(List.of(new DailyOrders(today.minusDays(6), 0, 1), new DailyOrders(today.minusDays(5), 1, 0)),
                statisticsService.ordersPerDay(today.minusDays(6), today.minusDays(5)));
        assertEquals(8, statisticsService.ordersPerDay(today.minusDays(7), today).stream()
                .mapToInt(DailyOrders::total).sum());
    }

    @Test
    void stockLevelsShowActiveProductsOfChosenCategory() throws SQLException {
        List<Product> all = statisticsService.stockLevels(null);

        assertEquals(9, all.size()); // DA-001 is inactive
        assertEquals(49, all.stream().mapToInt(Product::physicalStock).sum());
        assertEquals(5, all.stream().mapToInt(Product::reservedQuantity).sum()); // reserved by ZAM/000008
        assertEquals(Set.of("AU-001", "AU-002", "AU-003"), statisticsService.stockLevels(categoryId("Audio")).stream()
                .map(Product::sku).collect(Collectors.toSet()));
        assertTrue(statisticsService.stockLevels(categoryId("Duże AGD")).isEmpty());
    }

    private static BigDecimal amountOn(List<DailyRevenue> revenue, LocalDate day) {
        return revenue.stream().filter(entry -> entry.day().equals(day)).findFirst().orElseThrow().amount();
    }

    private LocalDate databaseToday() throws SQLException {
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement("SELECT CURRENT_DATE");
             ResultSet row = statement.executeQuery()) {
            row.next();
            return row.getObject(1, LocalDate.class);
        }
    }

    private long categoryId(String name) throws SQLException {
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement("SELECT id FROM categories WHERE name = ?")) {
            statement.setString(1, name);
            try (ResultSet row = statement.executeQuery()) {
                row.next();
                return row.getLong(1);
            }
        }
    }

    private void execute(String sql) throws SQLException {
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.executeUpdate();
        }
    }
}
