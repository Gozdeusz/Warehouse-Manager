package pl.warehousemanager.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import pl.warehousemanager.exception.AuthorizationException;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.DailyOrders;
import pl.warehousemanager.model.DailyRevenue;
import pl.warehousemanager.model.MovementFilter;
import pl.warehousemanager.model.Product;
import pl.warehousemanager.model.ProductFilter;
import pl.warehousemanager.model.Role;
import pl.warehousemanager.model.User;
import pl.warehousemanager.repository.OrderRepository;
import pl.warehousemanager.repository.ProductRepository;
import pl.warehousemanager.repository.StatisticsRepository;
import pl.warehousemanager.repository.StockMovementRepository;
import pl.warehousemanager.testsupport.TestTransactions;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class StatisticsServiceTest {

    private static final User EMPLOYEE = new User(2, "jkowalski", "Jan Kowalski", Role.EMPLOYEE, true, null);
    private static final LocalDate DAY = LocalDate.of(2026, 12, 8);
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final StatisticsRepository statistics = mock(StatisticsRepository.class);
    private final ProductRepository products = mock(ProductRepository.class);
    private final OrderRepository orders = mock(OrderRepository.class);
    private final StockMovementRepository movements = mock(StockMovementRepository.class);
    private final SessionContext session = new SessionContext();
    private StatisticsService statisticsService;

    @BeforeEach
    void setUp() throws SQLException {
        statisticsService = new StatisticsService(TestTransactions.withMockedConnection(), statistics, products,
                orders, movements, session);
        session.start(EMPLOYEE);
    }

    @Test
    void daysWithoutOrdersCountAsZero() throws SQLException {
        when(statistics.ordersPerDay(any(), eq(DAY.minusDays(2)), eq(DAY)))
                .thenReturn(List.of(new DailyOrders(DAY.minusDays(1), 1, 2)));

        assertEquals(List.of(new DailyOrders(DAY.minusDays(2), 0, 0), new DailyOrders(DAY.minusDays(1), 1, 2),
                new DailyOrders(DAY, 0, 0)), statisticsService.ordersPerDay(DAY.minusDays(2), DAY));
    }

    @Test
    void daysWithoutRevenueCountAsZero() throws SQLException {
        when(statistics.revenuePerDay(any(), eq(DAY.minusDays(2)), eq(DAY)))
                .thenReturn(List.of(new DailyRevenue(DAY, new BigDecimal("238.00"))));

        assertEquals(List.of(new DailyRevenue(DAY.minusDays(2), ZERO), new DailyRevenue(DAY.minusDays(1), ZERO),
                new DailyRevenue(DAY, new BigDecimal("238.00"))),
                statisticsService.revenuePerDay(DAY.minusDays(2), DAY));
    }

    @Test
    void periodMayCoverNinetyDays() throws SQLException {
        LocalDate from = DAY.minusDays(89);

        assertEquals(90, statisticsService.ordersPerDay(from, DAY).size());
        assertEquals(90, statisticsService.revenuePerDay(from, DAY).size());
        verify(statistics).ordersPerDay(any(), eq(from), eq(DAY));
    }

    @Test
    void rejectsPeriodLongerThanNinetyDays() {
        assertThrows(ValidationException.class, () -> statisticsService.ordersPerDay(DAY.minusDays(90), DAY));
        assertThrows(ValidationException.class, () -> statisticsService.revenuePerDay(DAY.minusDays(90), DAY));
        verifyNoInteractions(statistics);
    }

    @Test
    void rejectsPeriodEndingBeforeItStarts() {
        assertThrows(ValidationException.class, () -> statisticsService.ordersPerDay(DAY, DAY.minusDays(1)));
        assertThrows(ValidationException.class, () -> statisticsService.revenuePerDay(DAY, DAY.minusDays(1)));
        verifyNoInteractions(statistics);
    }

    @Test
    void rejectsPeriodWithoutDate() {
        assertThrows(ValidationException.class, () -> statisticsService.ordersPerDay(null, DAY));
        assertThrows(ValidationException.class, () -> statisticsService.revenuePerDay(DAY, null));
        verifyNoInteractions(statistics);
    }

    @Test
    void stockLevelsLeaveOutInactiveProducts() throws SQLException {
        Product active = product(1, true);
        when(products.search(any(), eq(new ProductFilter(null, 3L, null))))
                .thenReturn(List.of(active, product(2, false)));

        assertEquals(List.of(active), statisticsService.stockLevels(3L));
    }

    @Test
    void dashboardEndsOverdueReservationsBeforeCountingOrders() throws SQLException {
        statisticsService.dashboard();

        InOrder calls = inOrder(orders, statistics);
        calls.verify(orders).expireOverdue(any());
        calls.verify(statistics).countAwaitingPayment(any());
        calls.verify(orders).find(any(), isNull(), eq(5));
        verify(movements).find(any(), eq(MovementFilter.ALL), eq(5));
    }

    @Test
    void loggedOutUserCannotReadStatistics() {
        session.clear();

        assertThrows(AuthorizationException.class, statisticsService::dashboard);
        assertThrows(AuthorizationException.class, () -> statisticsService.stockLevels(null));
        assertThrows(AuthorizationException.class, () -> statisticsService.ordersPerDay(DAY, DAY));
        assertThrows(AuthorizationException.class, () -> statisticsService.revenuePerDay(DAY, DAY));
        verifyNoInteractions(statistics, products, orders, movements);
    }

    private static Product product(long id, boolean active) {
        return new Product(id, "SKU-" + id, "Produkt " + id, 3, "Audio", 1, "Sony", new BigDecimal("10.00"),
                new BigDecimal("20.00"), 5, 0, 1, active);
    }
}
