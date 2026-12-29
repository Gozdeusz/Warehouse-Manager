package pl.warehousemanager.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import pl.warehousemanager.exception.AuthorizationException;
import pl.warehousemanager.exception.InsufficientStockException;
import pl.warehousemanager.exception.InvalidOrderStateException;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.CustomerData;
import pl.warehousemanager.model.DeliveryType;
import pl.warehousemanager.model.MovementType;
import pl.warehousemanager.model.NewOrder;
import pl.warehousemanager.model.Order;
import pl.warehousemanager.model.OrderItem;
import pl.warehousemanager.model.OrderLine;
import pl.warehousemanager.model.OrderStatus;
import pl.warehousemanager.model.Role;
import pl.warehousemanager.model.User;
import pl.warehousemanager.repository.OrderRepository;
import pl.warehousemanager.repository.OrderRepository.LockedOrder;
import pl.warehousemanager.repository.ProductRepository;
import pl.warehousemanager.repository.ProductRepository.LockedProduct;
import pl.warehousemanager.repository.StockMovementRepository;
import pl.warehousemanager.testsupport.TestTransactions;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OrderServiceTest {

    private static final User EMPLOYEE = new User(2, "jkowalski", "Jan Kowalski", Role.EMPLOYEE, true, null);
    private static final User ADMIN = new User(1, "admin", "Administrator", Role.ADMIN, true, null);
    private static final LockedProduct MOUNT =
            new LockedProduct(3, "TV-003", "Uchwyt ścienny", 10, new BigDecimal("129.00"), true);
    private static final LockedProduct HEADPHONES =
            new LockedProduct(7, "AU-002", "Słuchawki bezprzewodowe", 8, new BigDecimal("299.00"), true);
    private static final OrderItem MOUNT_ITEM =
            new OrderItem(3, "TV-003", "Uchwyt ścienny", 1, new BigDecimal("129.00"));
    private static final OrderItem HEADPHONES_ITEM =
            new OrderItem(7, "AU-002", "Słuchawki bezprzewodowe", 2, new BigDecimal("299.00"));
    private static final CustomerData CUSTOMER =
            new CustomerData(DeliveryType.PICKUP, "Jan", "Nowak", "+48 600 100 200", null);

    private final OrderRepository orders = mock(OrderRepository.class);
    private final ProductRepository products = mock(ProductRepository.class);
    private final StockMovementRepository movements = mock(StockMovementRepository.class);
    private final SessionContext session = new SessionContext();
    private OrderService orderService;

    @BeforeEach
    void setUp() throws SQLException {
        orderService = new OrderService(TestTransactions.withMockedConnection(), orders, products, movements, session);
        session.start(EMPLOYEE);
        when(products.lockForOrder(any(), eq(List.of(3L, 7L)))).thenReturn(List.of(MOUNT, HEADPHONES));
        when(orders.reservedQuantities(any(), any())).thenReturn(Map.of(7L, 3));
        when(orders.insert(any(), any(), any(), eq(2L))).thenReturn(42L);
        when(orders.findById(any(), eq(42L))).thenReturn(Optional.of(mock(Order.class)));
        when(orders.findItems(any(), eq(42L))).thenReturn(List.of(MOUNT_ITEM, HEADPHONES_ITEM));
        when(products.decreaseStock(any(), anyLong(), anyInt())).thenReturn(true);
    }

    @Test
    void createsOrderWithCatalogPricesAfterLockingProducts() throws SQLException {
        List<OrderLine> lines = List.of(new OrderLine(7, 2), new OrderLine(3, 1));

        orderService.create(new NewOrder(DeliveryType.SHIPPING, " Jan Nowak ", "+48 600 100 200", " ul. Lipowa 1 ",
                lines));

        InOrder order = inOrder(products, orders);
        order.verify(products).lockForOrder(any(), eq(List.of(3L, 7L)));
        order.verify(orders).reservedQuantities(any(), eq(List.of(3L, 7L)));
        order.verify(orders).insert(any(), eq(new NewOrder(DeliveryType.SHIPPING, "Jan Nowak", "+48 600 100 200",
                "ul. Lipowa 1", lines)), eq(new BigDecimal("727.00")), eq(2L));
        order.verify(orders).updateNumber(any(), eq(42L), eq("ZAM/000042"));
        order.verify(orders).insertItem(any(), eq(42L), eq(MOUNT_ITEM));
        order.verify(orders).insertItem(any(), eq(42L), eq(HEADPHONES_ITEM));
        verifyNoInteractions(movements);
        verify(products, never()).decreaseStock(any(), anyLong(), anyInt());
    }

    @Test
    void pickupOrderIsSavedWithoutAddress() throws SQLException {
        List<OrderLine> lines = List.of(new OrderLine(3, 1));
        when(products.lockForOrder(any(), eq(List.of(3L)))).thenReturn(List.of(MOUNT));

        orderService.create(new NewOrder(DeliveryType.PICKUP, "Jan Nowak", "600100200", "ul. Lipowa 1", lines));

        verify(orders).insert(any(), eq(new NewOrder(DeliveryType.PICKUP, "Jan Nowak", "+48 600 100 200", null, lines)),
                eq(new BigDecimal("129.00")), eq(2L));
    }

    @Test
    void rejectsInvalidOrderBeforeUsingDatabase() {
        List<OrderLine> lines = List.of(new OrderLine(3, 1));

        assertInvalid(new NewOrder(null, "Jan Nowak", "600100200", null, lines));
        assertInvalid(new NewOrder(DeliveryType.PICKUP, " ", "600100200", null, lines));
        assertInvalid(new NewOrder(DeliveryType.PICKUP, "Jan Nowak", null, null, lines));
        assertInvalid(new NewOrder(DeliveryType.PICKUP, "Jan Nowak", "600 100 20", null, lines));
        assertInvalid(new NewOrder(DeliveryType.PICKUP, "Jan Nowak", "600100200 wew. 5", null, lines));
        assertInvalid(new NewOrder(DeliveryType.SHIPPING, "Jan Nowak", "600100200", " ", lines));
        assertInvalid(new NewOrder(DeliveryType.PICKUP, "Jan Nowak", "600100200", null, null));
        assertInvalid(new NewOrder(DeliveryType.PICKUP, "Jan Nowak", "600100200", null, List.of()));
        assertInvalid(new NewOrder(DeliveryType.PICKUP, "Jan Nowak", "600100200", null, List.of(new OrderLine(3, 0))));
        assertInvalid(new NewOrder(DeliveryType.PICKUP, "Jan Nowak", "600100200", null, List.of(new OrderLine(3, -1))));
        assertInvalid(new NewOrder(DeliveryType.PICKUP, "Jan Nowak", "600100200", null,
                List.of(new OrderLine(3, 1), new OrderLine(3, 2))));
        verifyNoInteractions(orders, products, movements);
    }

    @Test
    void rejectsWholeOrderWhenAnyLineExceedsAvailableQuantity() throws SQLException {
        NewOrder order = new NewOrder(DeliveryType.PICKUP, "Jan Nowak", "600100200", null,
                List.of(new OrderLine(3, 1), new OrderLine(7, 6)));

        InsufficientStockException error = assertThrows(InsufficientStockException.class,
                () -> orderService.create(order));

        assertTrue(error.getMessage().contains("AU-002"), error.getMessage());
        assertTrue(error.getMessage().contains("dostępne 5, zamówiono 6"), error.getMessage());
        verify(orders, never()).insert(any(), any(), any(), anyLong());
    }

    @Test
    void rejectsInactiveOrMissingProduct() throws SQLException {
        NewOrder order = new NewOrder(DeliveryType.PICKUP, "Jan Nowak", "600100200", null,
                List.of(new OrderLine(3, 1), new OrderLine(7, 1)));

        when(products.lockForOrder(any(), any())).thenReturn(List.of(MOUNT,
                new LockedProduct(7, "AU-002", "Słuchawki bezprzewodowe", 8, new BigDecimal("299.00"), false)));
        assertThrows(InsufficientStockException.class, () -> orderService.create(order));

        when(products.lockForOrder(any(), any())).thenReturn(List.of(MOUNT));
        assertThrows(InsufficientStockException.class, () -> orderService.create(order));

        verify(orders, never()).insert(any(), any(), any(), anyLong());
    }

    @Test
    void ordersAreForEveryLoggedInUserOnly() throws SQLException {
        session.start(ADMIN);
        orderService.find(null);
        verify(orders).find(any(), isNull(), eq(Integer.MAX_VALUE));

        session.clear();
        assertThrows(AuthorizationException.class, () -> orderService.find(null));
        assertThrows(AuthorizationException.class, () -> orderService.findNewest(null, 30));
        assertThrows(AuthorizationException.class, () -> orderService.create(new NewOrder(DeliveryType.PICKUP,
                "Jan Nowak", "600100200", null, List.of(new OrderLine(3, 1)))));
        assertThrows(AuthorizationException.class, () -> orderService.pay(42));
        assertThrows(AuthorizationException.class, () -> orderService.cancel(42));
        assertThrows(AuthorizationException.class, () -> orderService.markShipped(42));
        assertThrows(AuthorizationException.class, () -> orderService.markCompleted(42));
        verifyNoInteractions(products, movements);
    }

    @Test
    void listEndsOverdueReservationsFirst() throws SQLException {
        orderService.findNewest(OrderStatus.NEW, 30);

        InOrder order = inOrder(orders);
        order.verify(orders).expireOverdue(any());
        order.verify(orders).find(any(), eq(OrderStatus.NEW), eq(30));
    }

    @Test
    void paymentTakesUnitsOffStockAndRecordsMovements() throws SQLException {
        givenOrder(OrderStatus.NEW, DeliveryType.SHIPPING, true);

        assertTrue(orderService.pay(42));

        InOrder order = inOrder(orders, products, movements);
        order.verify(orders).lockById(any(), eq(42L));
        order.verify(products).lockForOrder(any(), eq(List.of(3L, 7L)));
        order.verify(products).decreaseStock(any(), eq(3L), eq(1));
        order.verify(movements).insert(any(), eq(3L), eq(MovementType.ORDER_OUT), eq(-1), eq("ZAM/000042"), eq(2L));
        order.verify(products).decreaseStock(any(), eq(7L), eq(2));
        order.verify(movements).insert(any(), eq(7L), eq(MovementType.ORDER_OUT), eq(-2), eq("ZAM/000042"), eq(2L));
        order.verify(orders).updateStatus(any(), eq(42L), eq(OrderStatus.PAID));
    }

    @Test
    void payingPaidOrderAgainChangesNothing() throws SQLException {
        givenOrder(OrderStatus.PAID, DeliveryType.SHIPPING, true);

        assertFalse(orderService.pay(42));

        verify(orders, never()).updateStatus(any(), anyLong(), any());
        verifyNoInteractions(products, movements);
    }

    @Test
    void paymentAfterReservationEndMarksOrderExpiredAndFails() throws SQLException {
        givenOrder(OrderStatus.NEW, DeliveryType.PICKUP, false);

        assertThrows(InvalidOrderStateException.class, () -> orderService.pay(42));

        verify(orders).updateStatus(any(), eq(42L), eq(OrderStatus.EXPIRED));
        verifyNoInteractions(products, movements);
    }

    @Test
    void paymentIsRejectedForCancelledOrExpiredOrder() throws SQLException {
        givenOrder(OrderStatus.CANCELLED, DeliveryType.PICKUP, false);
        assertThrows(InvalidOrderStateException.class, () -> orderService.pay(42));

        givenOrder(OrderStatus.EXPIRED, DeliveryType.PICKUP, false);
        assertThrows(InvalidOrderStateException.class, () -> orderService.pay(42));

        verify(orders, never()).updateStatus(any(), anyLong(), any());
        verifyNoInteractions(products, movements);
    }

    @Test
    void paymentFailsWhenStockIsShort() throws SQLException {
        givenOrder(OrderStatus.NEW, DeliveryType.PICKUP, true);
        when(products.decreaseStock(any(), eq(7L), eq(2))).thenReturn(false);

        assertThrows(InsufficientStockException.class, () -> orderService.pay(42));

        verify(orders, never()).updateStatus(any(), anyLong(), any());
    }

    @Test
    void cancellingNewOrderOnlyReleasesReservation() throws SQLException {
        givenOrder(OrderStatus.NEW, DeliveryType.PICKUP, true);

        assertTrue(orderService.cancel(42));

        verify(orders).updateStatus(any(), eq(42L), eq(OrderStatus.CANCELLED));
        verifyNoInteractions(products, movements);
    }

    @Test
    void cancellingPaidOrderReturnsUnitsToStock() throws SQLException {
        givenOrder(OrderStatus.PAID, DeliveryType.PICKUP, false);

        assertTrue(orderService.cancel(42));

        InOrder order = inOrder(orders, products, movements);
        order.verify(products).lockForOrder(any(), eq(List.of(3L, 7L)));
        order.verify(products).increaseStock(any(), eq(3L), eq(1));
        order.verify(movements).insert(any(), eq(3L), eq(MovementType.ORDER_CANCEL_IN), eq(1), eq("ZAM/000042"),
                eq(2L));
        order.verify(products).increaseStock(any(), eq(7L), eq(2));
        order.verify(movements).insert(any(), eq(7L), eq(MovementType.ORDER_CANCEL_IN), eq(2), eq("ZAM/000042"),
                eq(2L));
        order.verify(orders).updateStatus(any(), eq(42L), eq(OrderStatus.CANCELLED));
    }

    @Test
    void cancellingAgainChangesNothing() throws SQLException {
        givenOrder(OrderStatus.CANCELLED, DeliveryType.PICKUP, false);

        assertFalse(orderService.cancel(42));

        verify(orders, never()).updateStatus(any(), anyLong(), any());
        verifyNoInteractions(products, movements);
    }

    @Test
    void shippedCompletedOrExpiredOrderCannotBeCancelled() throws SQLException {
        for (OrderStatus status : List.of(OrderStatus.SHIPPED, OrderStatus.COMPLETED, OrderStatus.EXPIRED)) {
            givenOrder(status, DeliveryType.SHIPPING, false);
            assertThrows(InvalidOrderStateException.class, () -> orderService.cancel(42), status.name());
        }
        verify(orders, never()).updateStatus(any(), anyLong(), any());
        verifyNoInteractions(products, movements);
    }

    @Test
    void shippingOrderIsShippedBeforeCompletion() throws SQLException {
        givenOrder(OrderStatus.PAID, DeliveryType.SHIPPING, false);
        assertThrows(InvalidOrderStateException.class, () -> orderService.markCompleted(42));
        assertTrue(orderService.markShipped(42));
        verify(orders).updateStatus(any(), eq(42L), eq(OrderStatus.SHIPPED));

        givenOrder(OrderStatus.SHIPPED, DeliveryType.SHIPPING, false);
        assertFalse(orderService.markShipped(42));
        assertTrue(orderService.markCompleted(42));
        verify(orders).updateStatus(any(), eq(42L), eq(OrderStatus.COMPLETED));
    }

    @Test
    void pickupOrderIsCompletedWithoutShipping() throws SQLException {
        givenOrder(OrderStatus.PAID, DeliveryType.PICKUP, false);
        assertThrows(InvalidOrderStateException.class, () -> orderService.markShipped(42));
        assertTrue(orderService.markCompleted(42));

        givenOrder(OrderStatus.COMPLETED, DeliveryType.PICKUP, false);
        assertFalse(orderService.markCompleted(42));

        givenOrder(OrderStatus.NEW, DeliveryType.PICKUP, true);
        assertThrows(InvalidOrderStateException.class, () -> orderService.markCompleted(42));

        verify(orders).updateStatus(any(), eq(42L), eq(OrderStatus.COMPLETED));
        verifyNoInteractions(products, movements);
    }

    @Test
    void unknownOrderIsReported() throws SQLException {
        when(orders.lockById(any(), eq(42L))).thenReturn(Optional.empty());

        assertThrows(ValidationException.class, () -> orderService.pay(42));
        assertThrows(ValidationException.class, () -> orderService.cancel(42));
        assertThrows(ValidationException.class, () -> orderService.markShipped(42));
    }

    @Test
    void orderNumberIsBuiltFromId() {
        assertEquals("ZAM/000001", OrderService.orderNumber(1));
        assertEquals("ZAM/1234567", OrderService.orderNumber(1_234_567));
    }

    // The order window adds units to an order awaiting payment, so they are reserved at once

    @Test
    void addedProductIsReservedAtItsCurrentPriceAfterLockingOrderThenProduct() throws SQLException {
        givenOrder(OrderStatus.NEW, DeliveryType.PICKUP, true);
        when(products.lockForOrder(any(), eq(List.of(7L)))).thenReturn(List.of(HEADPHONES));

        orderService.addItem(42, 7, 2);

        InOrder calls = inOrder(orders, products);
        calls.verify(orders).lockById(any(), eq(42L));
        calls.verify(products).lockForOrder(any(), eq(List.of(7L)));
        calls.verify(orders).reservedQuantities(any(), eq(List.of(7L)));
        calls.verify(orders).insertItem(any(), eq(42L),
                eq(new OrderItem(7, "AU-002", "Słuchawki bezprzewodowe", 2, new BigDecimal("299.00"))));
        calls.verify(orders).updateTotal(any(), eq(42L));
    }

    @Test
    void productAlreadyInTheOrderGetsMoreUnitsOnItsLine() throws SQLException {
        givenOrder(OrderStatus.NEW, DeliveryType.PICKUP, true);
        when(products.lockForOrder(any(), eq(List.of(7L)))).thenReturn(List.of(HEADPHONES));
        when(orders.changeItemQuantity(any(), eq(42L), eq(7L), eq(5))).thenReturn(true);

        orderService.addItem(42, 7, 5); // 8 in stock, 3 reserved: exactly the available units

        verify(orders, never()).insertItem(any(), anyLong(), any());
        verify(orders).updateTotal(any(), eq(42L));
    }

    @Test
    void addingMoreThanAvailableChangesNothing() throws SQLException {
        givenOrder(OrderStatus.NEW, DeliveryType.PICKUP, true);
        when(products.lockForOrder(any(), eq(List.of(7L)))).thenReturn(List.of(HEADPHONES));

        InsufficientStockException error =
                assertThrows(InsufficientStockException.class, () -> orderService.addItem(42, 7, 6));

        assertEquals("Za mało sztuk produktu Słuchawki bezprzewodowe (AU-002): dostępne 5, zamówiono 6.",
                error.getMessage());
        verify(orders, never()).changeItemQuantity(any(), anyLong(), anyLong(), anyInt());
        verify(orders, never()).insertItem(any(), anyLong(), any());
        verify(orders, never()).updateTotal(any(), anyLong());
    }

    @Test
    void inactiveProductCannotBeAdded() throws SQLException {
        givenOrder(OrderStatus.NEW, DeliveryType.PICKUP, true);
        when(products.lockForOrder(any(), eq(List.of(7L)))).thenReturn(List.of(
                new LockedProduct(7, "AU-002", "Słuchawki bezprzewodowe", 8, new BigDecimal("299.00"), false)));

        assertThrows(InsufficientStockException.class, () -> orderService.addItem(42, 7, 1));
        verify(orders, never()).insertItem(any(), anyLong(), any());
    }

    @Test
    void addedQuantityMustBePositive() {
        assertThrows(ValidationException.class, () -> orderService.addItem(42, 7, 0));
        verifyNoInteractions(orders, products);
    }

    @Test
    void onlyTheAuthorChangesTheOrderInItsWindow() throws SQLException {
        when(orders.lockById(any(), eq(42L))).thenReturn(Optional.of(
                new LockedOrder(42, "ZAM/000042", DeliveryType.PICKUP, OrderStatus.NEW, true, ADMIN.id())));

        assertThrows(AuthorizationException.class, () -> orderService.addItem(42, 7, 1));
        assertThrows(AuthorizationException.class, () -> orderService.decreaseItem(42, 7));
        assertThrows(AuthorizationException.class, () -> orderService.save(42, CUSTOMER));
        assertThrows(AuthorizationException.class, () -> orderService.abandon(42));
        assertNothingChangedInTheWindow();
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"PAID", "SHIPPED", "COMPLETED", "CANCELLED", "EXPIRED"})
    void orderThatNoLongerAwaitsPaymentCannotBeChangedInItsWindow(OrderStatus status) throws SQLException {
        givenOrder(status, DeliveryType.SHIPPING, false);

        assertThrows(InvalidOrderStateException.class, () -> orderService.addItem(42, 7, 1));
        assertThrows(InvalidOrderStateException.class, () -> orderService.decreaseItem(42, 7));
        assertThrows(InvalidOrderStateException.class, () -> orderService.save(42, CUSTOMER));
        assertThrows(InvalidOrderStateException.class, () -> orderService.abandon(42));
        assertNothingChangedInTheWindow();
    }

    @Test
    void orderWhoseReservationEndedCannotBeChangedInItsWindow() throws SQLException {
        givenOrder(OrderStatus.NEW, DeliveryType.PICKUP, false);

        InvalidOrderStateException error =
                assertThrows(InvalidOrderStateException.class, () -> orderService.addItem(42, 7, 1));

        assertEquals("Zamówienia ZAM/000042 nie można już zmieniać: ma status „Wygasłe”.", error.getMessage());
        assertNothingChangedInTheWindow();
    }

    @Test
    void firstUnitStartsTheOrderWithTheCustomersFullNameAndPhoneWithPrefix() throws SQLException {
        when(products.lockForOrder(any(), eq(List.of(3L)))).thenReturn(List.of(MOUNT));

        orderService.start(new CustomerData(DeliveryType.PICKUP, " Jan ", " Nowak ", "600100200", "ul. Lipowa 1"),
                3, 2);

        verify(orders).insert(any(), eq(new NewOrder(DeliveryType.PICKUP, "Jan Nowak", "+48 600 100 200", null,
                List.of(new OrderLine(3, 2)))), eq(new BigDecimal("258.00")), eq(2L));
    }

    @Test
    void firstAndLastNameAreRequiredSeparately() {
        ValidationException noFirstName = assertThrows(ValidationException.class, () -> orderService.start(
                new CustomerData(DeliveryType.PICKUP, " ", "Nowak", "600100200", null), 3, 1));
        ValidationException noLastName = assertThrows(ValidationException.class, () -> orderService.start(
                new CustomerData(DeliveryType.PICKUP, "Jan", "", "600100200", null), 3, 1));

        assertEquals("Pole „Imię” jest wymagane.", noFirstName.getMessage());
        assertEquals("Pole „Nazwisko” jest wymagane.", noLastName.getMessage());
        verifyNoInteractions(orders, products);
    }

    @Test
    void minusTakesOneUnitOffTheLine() throws SQLException {
        givenOrder(OrderStatus.NEW, DeliveryType.PICKUP, true);
        when(orders.itemQuantity(any(), eq(42L), eq(7L))).thenReturn(3);
        when(orders.changeItemQuantity(any(), eq(42L), eq(7L), eq(-1))).thenReturn(true);

        orderService.decreaseItem(42, 7);

        InOrder calls = inOrder(orders);
        calls.verify(orders).lockById(any(), eq(42L));
        calls.verify(orders).changeItemQuantity(any(), eq(42L), eq(7L), eq(-1));
        calls.verify(orders).updateTotal(any(), eq(42L));
        verify(orders, never()).deleteItem(any(), anyLong(), anyLong());
        verifyNoInteractions(products);
    }

    @Test
    void lineGoesWithItsLastUnit() throws SQLException {
        givenOrder(OrderStatus.NEW, DeliveryType.PICKUP, true);
        when(orders.itemQuantity(any(), eq(42L), eq(7L))).thenReturn(1);
        when(orders.countItems(any(), eq(42L))).thenReturn(2);
        when(orders.deleteItem(any(), eq(42L), eq(7L))).thenReturn(true);

        orderService.decreaseItem(42, 7);

        verify(orders).deleteItem(any(), eq(42L), eq(7L));
        verify(orders).updateTotal(any(), eq(42L));
        verify(orders, never()).changeItemQuantity(any(), anyLong(), anyLong(), anyInt());
    }

    @Test
    void lastUnitOfTheOrderStays() throws SQLException {
        givenOrder(OrderStatus.NEW, DeliveryType.PICKUP, true);
        when(orders.itemQuantity(any(), eq(42L), eq(7L))).thenReturn(1);
        when(orders.countItems(any(), eq(42L))).thenReturn(1);

        ValidationException error = assertThrows(ValidationException.class, () -> orderService.decreaseItem(42, 7));

        assertEquals("Zamówienie musi mieć co najmniej jedną pozycję. "
                + "Aby z niego zrezygnować, użyj „Anuluj zamówienie”.", error.getMessage());
        verify(orders, never()).deleteItem(any(), anyLong(), anyLong());
        verify(orders, never()).updateTotal(any(), anyLong());
    }

    @Test
    void minusOfALineThatIsGoneChangesNothing() throws SQLException {
        givenOrder(OrderStatus.NEW, DeliveryType.PICKUP, true);

        orderService.decreaseItem(42, 7);

        verify(orders, never()).changeItemQuantity(any(), anyLong(), anyLong(), anyInt());
        verify(orders, never()).deleteItem(any(), anyLong(), anyLong());
        verify(orders, never()).updateTotal(any(), anyLong());
    }

    @Test
    void savedCustomerDetailsAreCheckedBeforeTheTransaction() {
        assertThrows(ValidationException.class, () -> orderService.save(42,
                new CustomerData(DeliveryType.SHIPPING, "Jan", "Nowak", "600 100 200", " ")));
        assertThrows(ValidationException.class, () -> orderService.save(42,
                new CustomerData(DeliveryType.PICKUP, "Jan", "Nowak", "12-34", null)));
        assertThrows(ValidationException.class, () -> orderService.save(42,
                new CustomerData(DeliveryType.PICKUP, "Jan", " ", "600 100 200", null)));
        verifyNoInteractions(orders, products);
    }

    @Test
    void savingStoresTheCheckedCustomerDetails() throws SQLException {
        givenOrder(OrderStatus.NEW, DeliveryType.PICKUP, true);
        when(products.lockActiveIds(any(), eq(List.of(3L, 7L)))).thenReturn(Set.of(3L, 7L));

        orderService.save(42, new CustomerData(DeliveryType.PICKUP, "  Jan ", " Nowak", "600-100-200", "ul. Polna 1"));

        verify(orders).updateCustomer(any(), eq(42L), eq(CUSTOMER));
    }

    @Test
    void orderWithAProductDeactivatedMeanwhileCannotBeSaved() throws SQLException {
        givenOrder(OrderStatus.NEW, DeliveryType.PICKUP, true);
        when(products.lockActiveIds(any(), eq(List.of(3L, 7L)))).thenReturn(Set.of(3L));

        InsufficientStockException error =
                assertThrows(InsufficientStockException.class, () -> orderService.save(42, CUSTOMER));

        assertEquals("Te produkty zostały dezaktywowane: Słuchawki bezprzewodowe (AU-002). "
                + "Usuń je z zamówienia i zapisz je ponownie.", error.getMessage());
        verify(orders, never()).updateCustomer(any(), anyLong(), any());
    }

    @Test
    void abandonedOrderIsCancelledWithoutStockChanges() throws SQLException {
        givenOrder(OrderStatus.NEW, DeliveryType.PICKUP, true);

        orderService.abandon(42);

        verify(orders).updateStatus(any(), eq(42L), eq(OrderStatus.CANCELLED));
        verify(products, never()).increaseStock(any(), anyLong(), anyInt());
        verifyNoInteractions(movements);
    }

    private void assertNothingChangedInTheWindow() throws SQLException {
        verify(products, never()).lockForOrder(any(), any());
        verify(orders, never()).insertItem(any(), anyLong(), any());
        verify(orders, never()).changeItemQuantity(any(), anyLong(), anyLong(), anyInt());
        verify(orders, never()).deleteItem(any(), anyLong(), anyLong());
        verify(orders, never()).updateCustomer(any(), anyLong(), any());
        verify(orders, never()).updateStatus(any(), anyLong(), any());
    }

    private void givenOrder(OrderStatus status, DeliveryType deliveryType, boolean reservationValid)
            throws SQLException {
        when(orders.lockById(any(), eq(42L)))
                .thenReturn(Optional.of(new LockedOrder(42, "ZAM/000042", deliveryType, status, reservationValid,
                        EMPLOYEE.id())));
    }

    private void assertInvalid(NewOrder order) {
        assertThrows(ValidationException.class, () -> orderService.create(order));
    }
}
