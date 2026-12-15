package pl.warehousemanager.service;

import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.DailyOrders;
import pl.warehousemanager.model.DailyRevenue;
import pl.warehousemanager.model.DashboardSummary;
import pl.warehousemanager.model.MovementFilter;
import pl.warehousemanager.model.Product;
import pl.warehousemanager.model.ProductFilter;
import pl.warehousemanager.repository.OrderRepository;
import pl.warehousemanager.repository.ProductRepository;
import pl.warehousemanager.repository.StatisticsRepository;
import pl.warehousemanager.repository.StockMovementRepository;
import pl.warehousemanager.repository.TransactionRunner;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Main panel and the three charts of the Statistics view (REQ 3.6), for every logged-in user. */
public class StatisticsService {

    /** The longest period a chart may cover (E-33). */
    public static final int MAX_DAYS = 90;
    private static final int RECENT = 5;
    private static final BigDecimal NO_REVENUE = new BigDecimal("0.00");

    private final TransactionRunner transactions;
    private final StatisticsRepository statistics;
    private final ProductRepository products;
    private final OrderRepository orders;
    private final StockMovementRepository movements;
    private final SessionContext session;

    public StatisticsService(TransactionRunner transactions, StatisticsRepository statistics,
                             ProductRepository products, OrderRepository orders, StockMovementRepository movements,
                             SessionContext session) {
        this.transactions = transactions;
        this.statistics = statistics;
        this.products = products;
        this.orders = orders;
        this.movements = movements;
        this.session = session;
    }

    /** Ends overdue reservations first, so the orders awaiting payment and the recent orders are current. */
    public DashboardSummary dashboard() {
        session.requireUser();
        return transactions.inTransaction(connection -> {
            orders.expireOverdue(connection);
            return new DashboardSummary(statistics.countActiveProducts(connection),
                    statistics.countBelowMinStock(connection), statistics.countAwaitingPayment(connection),
                    statistics.revenueToday(connection), orders.find(connection, null, RECENT),
                    movements.find(connection, MovementFilter.ALL, RECENT));
        });
    }

    /** Active products, of one category or all (null); physical stock = available + reserved units. */
    public List<Product> stockLevels(Long categoryId) {
        session.requireUser();
        List<Product> found = transactions.inTransaction(
                connection -> products.search(connection, new ProductFilter(null, categoryId, null)));
        return found.stream().filter(Product::active).toList();
    }

    /** Orders created on each day of the period (both dates inclusive); days without orders count as zero. */
    public List<DailyOrders> ordersPerDay(LocalDate from, LocalDate to) {
        session.requireUser();
        checkPeriod(from, to);
        Map<LocalDate, DailyOrders> found = byDay(
                transactions.inTransaction(connection -> statistics.ordersPerDay(connection, from, to)),
                DailyOrders::day);
        return from.datesUntil(to.plusDays(1))
                .map(day -> found.getOrDefault(day, new DailyOrders(day, 0, 0)))
                .toList();
    }

    /** Revenue of each day of the period (both dates inclusive); days without completed orders count as zero. */
    public List<DailyRevenue> revenuePerDay(LocalDate from, LocalDate to) {
        session.requireUser();
        checkPeriod(from, to);
        Map<LocalDate, DailyRevenue> found = byDay(
                transactions.inTransaction(connection -> statistics.revenuePerDay(connection, from, to)),
                DailyRevenue::day);
        return from.datesUntil(to.plusDays(1))
                .map(day -> found.getOrDefault(day, new DailyRevenue(day, NO_REVENUE)))
                .toList();
    }

    private static void checkPeriod(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw new ValidationException("Wybierz datę „od” i datę „do”.");
        }
        if (from.isAfter(to)) {
            throw new ValidationException("Data „od” nie może być późniejsza niż data „do”.");
        }
        if (ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
            throw new ValidationException("Okres może obejmować najwyżej " + MAX_DAYS + " dni.");
        }
    }

    private static <T> Map<LocalDate, T> byDay(List<T> days, Function<T, LocalDate> day) {
        return days.stream().collect(Collectors.toMap(day, Function.identity()));
    }
}
