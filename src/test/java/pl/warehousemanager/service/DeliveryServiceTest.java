package pl.warehousemanager.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import pl.warehousemanager.exception.AuthorizationException;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.DeliveryFilter;
import pl.warehousemanager.model.DeliveryItem;
import pl.warehousemanager.model.DeliveryLine;
import pl.warehousemanager.model.DeliveryStatus;
import pl.warehousemanager.model.MovementType;
import pl.warehousemanager.model.ReceivedQuantity;
import pl.warehousemanager.model.Role;
import pl.warehousemanager.model.Supplier;
import pl.warehousemanager.model.User;
import pl.warehousemanager.repository.DeliveryRepository;
import pl.warehousemanager.repository.DeliveryRepository.LockedDelivery;
import pl.warehousemanager.repository.ProductRepository;
import pl.warehousemanager.repository.StockMovementRepository;
import pl.warehousemanager.repository.SupplierRepository;
import pl.warehousemanager.testsupport.TestTransactions;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DeliveryServiceTest {

    private static final User EMPLOYEE = new User(2, "jkowalski", "Jan Kowalski", Role.EMPLOYEE, true, null);
    private static final DeliveryLine TVS = new DeliveryLine(7, 5, new BigDecimal("1199.00"));
    private static final DeliveryLine MOUNTS = new DeliveryLine(3, 20, null);
    private static final List<ReceivedQuantity> ALL_COUNTED = List.of(new ReceivedQuantity(3, 20),
            new ReceivedQuantity(7, 5), new ReceivedQuantity(9, 4));

    private final SupplierRepository suppliers = mock(SupplierRepository.class);
    private final ProductRepository products = mock(ProductRepository.class);
    private final DeliveryRepository deliveries = mock(DeliveryRepository.class);
    private final StockMovementRepository movements = mock(StockMovementRepository.class);
    private final SessionContext session = new SessionContext();
    private DeliveryService deliveryService;

    @BeforeEach
    void setUp() throws SQLException {
        deliveryService = new DeliveryService(TestTransactions.withMockedConnection(), suppliers, products, deliveries,
                movements, session);
        session.start(EMPLOYEE);
        when(suppliers.findById(any(), eq(1L)))
                .thenReturn(Optional.of(new Supplier(1, "Hurtownia RTV Antena", null, null, null, true)));
        when(products.lockActiveIds(any(), any())).thenReturn(Set.of(3L, 7L));
        when(deliveries.insert(any(), eq(1L), eq(2L))).thenReturn(42L);
        when(deliveries.lock(any(), eq(42L)))
                .thenReturn(Optional.of(new LockedDelivery("PZ/000042", DeliveryStatus.ORDERED)));
        when(deliveries.findItems(any(), eq(42L))).thenReturn(List.of(
                new DeliveryItem(3, "TV-003", "Uchwyt ścienny", 20, null, null),
                new DeliveryItem(7, "TV-001", "Telewizor", 5, null, new BigDecimal("1199.00")),
                new DeliveryItem(9, "AU-003", "Głośnik", 4, null, null)));
        when(deliveries.markReceived(any(), eq(42L), eq(2L))).thenReturn(true);
    }

    @Test
    void employeeOrdersFromSupplierWithoutChangingStock() throws SQLException {
        assertEquals("PZ/000042", deliveryService.order(1L, List.of(TVS, MOUNTS)));

        InOrder order = inOrder(suppliers, products, deliveries);
        order.verify(suppliers).findById(any(), eq(1L));
        order.verify(products).lockActiveIds(any(), eq(Set.of(3L, 7L)));
        order.verify(deliveries).insert(any(), eq(1L), eq(2L));
        order.verify(deliveries).updateNumber(any(), eq(42L), eq("PZ/000042"));
        order.verify(deliveries).insertItem(any(), eq(42L), eq(MOUNTS));
        order.verify(deliveries).insertItem(any(), eq(42L), eq(TVS));
        verify(products, never()).increaseStock(any(), anyLong(), anyInt());
        verifyNoInteractions(movements);
    }

    @Test
    void receiptIncreasesStockByCountedQuantitiesInProductIdOrder() throws SQLException {
        assertEquals("PZ/000042", deliveryService.receive(42L, List.of(
                new ReceivedQuantity(7, 3), new ReceivedQuantity(9, 0), new ReceivedQuantity(3, 20))));

        InOrder order = inOrder(products, deliveries, movements);
        order.verify(deliveries).lock(any(), eq(42L));
        order.verify(products).lockActiveIds(any(), eq(Set.of(3L, 7L)));
        order.verify(deliveries).receiveItem(any(), eq(42L), eq(3L), eq(20));
        order.verify(products).increaseStock(any(), eq(3L), eq(20));
        order.verify(movements).insert(any(), eq(3L), eq(MovementType.DELIVERY), eq(20), eq("PZ/000042"), eq(2L));
        order.verify(deliveries).receiveItem(any(), eq(42L), eq(7L), eq(3));
        order.verify(products).increaseStock(any(), eq(7L), eq(3));
        order.verify(movements).insert(any(), eq(7L), eq(MovementType.DELIVERY), eq(3), eq("PZ/000042"), eq(2L));
        order.verify(deliveries).receiveItem(any(), eq(42L), eq(9L), eq(0));
        order.verify(deliveries).markReceived(any(), eq(42L), eq(2L));
        verify(products, never()).increaseStock(any(), eq(9L), anyInt());
        verify(movements, never()).insert(any(), eq(9L), any(), anyInt(), any(), anyLong());
    }

    @Test
    void rejectsInvalidCountsBeforeUsingDatabase() {
        assertInvalidReceipt(null);
        assertInvalidReceipt(List.of());
        assertInvalidReceipt(List.of(new ReceivedQuantity(3, -1), new ReceivedQuantity(7, 5),
                new ReceivedQuantity(9, 4)));
        assertInvalidReceipt(List.of(new ReceivedQuantity(3, 1), new ReceivedQuantity(3, 2)));
        assertInvalidReceipt(List.of(new ReceivedQuantity(3, 0), new ReceivedQuantity(7, 0),
                new ReceivedQuantity(9, 0)));
        verifyNoInteractions(products, deliveries, movements);
    }

    @Test
    void rejectsCountsNotMatchingOrder() throws SQLException {
        assertInvalidReceipt(List.of(new ReceivedQuantity(3, 21), new ReceivedQuantity(7, 5),
                new ReceivedQuantity(9, 4)));
        assertInvalidReceipt(List.of(new ReceivedQuantity(3, 20), new ReceivedQuantity(7, 5)));
        assertInvalidReceipt(List.of(new ReceivedQuantity(3, 20), new ReceivedQuantity(7, 5),
                new ReceivedQuantity(9, 4), new ReceivedQuantity(11, 1)));

        verify(deliveries, never()).receiveItem(any(), anyLong(), anyLong(), anyInt());
        verify(products, never()).increaseStock(any(), anyLong(), anyInt());
        verify(deliveries, never()).markReceived(any(), anyLong(), anyLong());
    }

    @Test
    void rejectsReceiptOfReceivedOrMissingDelivery() throws SQLException {
        when(deliveries.lock(any(), eq(42L)))
                .thenReturn(Optional.of(new LockedDelivery("PZ/000042", DeliveryStatus.RECEIVED)));
        when(deliveries.lock(any(), eq(43L))).thenReturn(Optional.empty());

        assertEquals("Ta dostawa została już przyjęta. Odśwież listę.", assertThrows(ValidationException.class,
                () -> deliveryService.receive(42L, ALL_COUNTED)).getMessage());
        assertThrows(ValidationException.class, () -> deliveryService.receive(43L, ALL_COUNTED));

        verify(deliveries, never()).receiveItem(any(), anyLong(), anyLong(), anyInt());
        verify(products, never()).increaseStock(any(), anyLong(), anyInt());
    }

    @Test
    void rejectsInvalidOrderBeforeUsingDatabase() {
        assertInvalid(null, List.of(TVS));
        assertInvalid(1L, null);
        assertInvalid(1L, List.of());
        assertInvalid(1L, List.of(new DeliveryLine(7, 0, null)));
        assertInvalid(1L, List.of(new DeliveryLine(7, -2, null)));
        assertInvalid(1L, List.of(new DeliveryLine(7, DeliveryService.MAX_QUANTITY + 1, null)));
        assertInvalid(1L, List.of(new DeliveryLine(7, 1_000_000_000, null)));
        assertInvalid(1L, List.of(new DeliveryLine(7, 5, BigDecimal.ZERO)));
        assertInvalid(1L, List.of(new DeliveryLine(7, 5, new BigDecimal("1.999"))));
        assertInvalid(1L, List.of(TVS, new DeliveryLine(7, 1, null)));
        verifyNoInteractions(suppliers, products, deliveries, movements);
    }

    @Test
    void itemMayHaveUpToThousandUnits() {
        DeliveryLine most = new DeliveryLine(7, DeliveryService.MAX_QUANTITY, null);

        assertEquals("PZ/000042", deliveryService.order(1L, List.of(most)));
        assertEquals(1000, DeliveryService.MAX_QUANTITY);
    }

    @Test
    void rejectsOrderFromInactiveSupplierOrOfInactiveProduct() throws SQLException {
        when(suppliers.findById(any(), eq(3L)))
                .thenReturn(Optional.of(new Supplier(3, "ChłodTech", null, null, null, false)));
        assertInvalid(3L, List.of(TVS));

        when(products.lockActiveIds(any(), any())).thenReturn(Set.of(7L));
        assertInvalid(1L, List.of(TVS, MOUNTS));

        verify(deliveries, never()).insert(any(), anyLong(), anyLong());
    }

    @Test
    void loggedOutUserCannotOrderOrReceive() {
        session.clear();

        assertThrows(AuthorizationException.class, () -> deliveryService.order(1L, List.of(TVS)));
        assertThrows(AuthorizationException.class, () -> deliveryService.receive(42L, ALL_COUNTED));
        verifyNoInteractions(suppliers, products, deliveries, movements);
    }

    @Test
    void deliveryListRejectsRangeEndingBeforeItStarts() throws SQLException {
        LocalDate day = LocalDate.of(2026, 12, 8);
        assertThrows(ValidationException.class,
                () -> deliveryService.find(new DeliveryFilter(null, day, day.minusDays(1))));
        verifyNoInteractions(deliveries);

        DeliveryFilter oneDay = new DeliveryFilter(1L, day, day);
        deliveryService.find(oneDay);
        verify(deliveries).find(any(), eq(oneDay));
    }

    @Test
    void loggedOutUserCannotReadDeliveries() {
        session.clear();

        assertThrows(AuthorizationException.class, () -> deliveryService.find(DeliveryFilter.ALL));
        assertThrows(AuthorizationException.class, () -> deliveryService.findItems(1L));
        assertThrows(AuthorizationException.class, () -> deliveryService.findSuppliers());
        verifyNoInteractions(suppliers, deliveries);
    }

    @Test
    void deliveryNumberIsBuiltFromId() {
        assertEquals("PZ/000001", DeliveryService.deliveryNumber(1));
        assertEquals("PZ/1234567", DeliveryService.deliveryNumber(1_234_567));
    }

    private void assertInvalid(Long supplierId, List<DeliveryLine> lines) {
        assertThrows(ValidationException.class, () -> deliveryService.order(supplierId, lines));
    }

    private void assertInvalidReceipt(List<ReceivedQuantity> counted) {
        assertThrows(ValidationException.class, () -> deliveryService.receive(42L, counted));
    }
}
