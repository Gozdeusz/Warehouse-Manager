package pl.warehousemanager.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import pl.warehousemanager.exception.AuthorizationException;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.DeliveryLine;
import pl.warehousemanager.model.MovementType;
import pl.warehousemanager.model.Role;
import pl.warehousemanager.model.Supplier;
import pl.warehousemanager.model.User;
import pl.warehousemanager.repository.DeliveryRepository;
import pl.warehousemanager.repository.ProductRepository;
import pl.warehousemanager.repository.StockMovementRepository;
import pl.warehousemanager.repository.SupplierRepository;
import pl.warehousemanager.testsupport.TestTransactions;

import java.math.BigDecimal;
import java.sql.SQLException;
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
    }

    @Test
    void employeeReceivesDeliveryWithLinesInProductIdOrder() throws SQLException {
        assertEquals("PZ/000042", deliveryService.receive(1L, List.of(TVS, MOUNTS)));

        InOrder order = inOrder(suppliers, products, deliveries, movements);
        order.verify(suppliers).findById(any(), eq(1L));
        order.verify(products).lockActiveIds(any(), eq(Set.of(3L, 7L)));
        order.verify(deliveries).insert(any(), eq(1L), eq(2L));
        order.verify(deliveries).updateNumber(any(), eq(42L), eq("PZ/000042"));
        order.verify(deliveries).insertItem(any(), eq(42L), eq(MOUNTS));
        order.verify(products).increaseStock(any(), eq(3L), eq(20));
        order.verify(movements).insert(any(), eq(3L), eq(MovementType.DELIVERY), eq(20), eq("PZ/000042"), eq(2L));
        order.verify(deliveries).insertItem(any(), eq(42L), eq(TVS));
        order.verify(products).increaseStock(any(), eq(7L), eq(5));
        order.verify(movements).insert(any(), eq(7L), eq(MovementType.DELIVERY), eq(5), eq("PZ/000042"), eq(2L));
    }

    @Test
    void rejectsInvalidDeliveryBeforeUsingDatabase() {
        assertInvalid(null, List.of(TVS));
        assertInvalid(1L, null);
        assertInvalid(1L, List.of());
        assertInvalid(1L, List.of(new DeliveryLine(7, 0, null)));
        assertInvalid(1L, List.of(new DeliveryLine(7, -2, null)));
        assertInvalid(1L, List.of(new DeliveryLine(7, 5, BigDecimal.ZERO)));
        assertInvalid(1L, List.of(new DeliveryLine(7, 5, new BigDecimal("1.999"))));
        assertInvalid(1L, List.of(TVS, new DeliveryLine(7, 1, null)));
        verifyNoInteractions(suppliers, products, deliveries, movements);
    }

    @Test
    void rejectsInactiveSupplierOrProduct() throws SQLException {
        when(suppliers.findById(any(), eq(3L)))
                .thenReturn(Optional.of(new Supplier(3, "ChłodTech", null, null, null, false)));
        assertInvalid(3L, List.of(TVS));

        when(products.lockActiveIds(any(), any())).thenReturn(Set.of(7L));
        assertInvalid(1L, List.of(TVS, MOUNTS));

        verify(deliveries, never()).insert(any(), anyLong(), anyLong());
        verify(products, never()).increaseStock(any(), anyLong(), anyInt());
    }

    @Test
    void loggedOutUserCannotReceiveDelivery() {
        session.clear();

        assertThrows(AuthorizationException.class, () -> deliveryService.receive(1L, List.of(TVS)));
        verifyNoInteractions(suppliers, products, deliveries, movements);
    }

    @Test
    void deliveryNumberIsBuiltFromId() {
        assertEquals("PZ/000001", DeliveryService.deliveryNumber(1));
        assertEquals("PZ/1234567", DeliveryService.deliveryNumber(1_234_567));
    }

    private void assertInvalid(Long supplierId, List<DeliveryLine> lines) {
        assertThrows(ValidationException.class, () -> deliveryService.receive(supplierId, lines));
    }
}
