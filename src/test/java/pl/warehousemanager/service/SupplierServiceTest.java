package pl.warehousemanager.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pl.warehousemanager.exception.AuthorizationException;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.Role;
import pl.warehousemanager.model.Supplier;
import pl.warehousemanager.model.SupplierData;
import pl.warehousemanager.model.User;
import pl.warehousemanager.repository.SupplierRepository;
import pl.warehousemanager.testsupport.TestTransactions;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SupplierServiceTest {

    private static final User ADMIN = new User(1, "admin", "Główny administrator", Role.ADMIN, true, null);
    private static final User EMPLOYEE = new User(2, "jkowalski", "Jan Kowalski", Role.EMPLOYEE, true, null);
    private static final Supplier ACTIVE = new Supplier(2, "Hurtownia AGD Domowo", "+48 000 000 102",
            "biuro@domowo.example.com", "ul. Testowa 15, 30-001 Kraków", true);
    private static final Supplier INACTIVE = new Supplier(3, "ChłodTech", null, null, null, false);
    private static final SupplierData NEW_SUPPLIER = new SupplierData("Hurtownia Sygnał", null, null, null);

    private final SupplierRepository suppliers = mock(SupplierRepository.class);
    private final SessionContext session = new SessionContext();
    private SupplierService supplierService;

    @BeforeEach
    void setUp() throws SQLException {
        supplierService = new SupplierService(TestTransactions.withMockedConnection(), suppliers, session);
        session.start(ADMIN);
    }

    @Test
    void employeeSeesOnlyActiveSuppliersAndCannotManageThem() throws SQLException {
        session.start(EMPLOYEE);
        when(suppliers.findAll(any())).thenReturn(List.of(ACTIVE, INACTIVE));

        assertEquals(List.of(ACTIVE), supplierService.findActive());
        assertThrows(AuthorizationException.class, () -> supplierService.findAll());
        assertThrows(AuthorizationException.class, () -> supplierService.add(NEW_SUPPLIER));
        assertThrows(AuthorizationException.class, () -> supplierService.update(2, NEW_SUPPLIER));
        assertThrows(AuthorizationException.class, () -> supplierService.setActive(2, false));
        verify(suppliers, never()).insert(any(), any());
        verify(suppliers, never()).update(any(), anyLong(), any());
        verify(suppliers, never()).updateActive(any(), anyLong(), anyBoolean());
    }

    @Test
    void addStoresEmptyOptionalFieldsAsNull() throws SQLException {
        Supplier stored = new Supplier(4, "Hurtownia Sygnał", null, null, null, true);
        when(suppliers.insert(any(), any())).thenReturn(4L);
        when(suppliers.findById(any(), eq(4L))).thenReturn(Optional.of(stored));

        assertEquals(stored, supplierService.add(new SupplierData(" Hurtownia Sygnał ", " ", "", null)));
        verify(suppliers).insert(any(), eq(NEW_SUPPLIER));
    }

    @Test
    void addRejectsInvalidOrTakenData() throws SQLException {
        when(suppliers.existsByName(any(), eq("Hurtownia AGD Domowo"), eq(0L))).thenReturn(true);

        assertInvalid(new SupplierData(" ", null, null, null));
        assertInvalid(new SupplierData("Hurtownia Sygnał", null, "biuro@sygnal", null));
        assertInvalid(new SupplierData("Hurtownia Sygnał", "1".repeat(31), null, null));
        assertInvalid(new SupplierData("Hurtownia AGD Domowo", null, null, null));
        verify(suppliers, never()).insert(any(), any());
    }

    private void assertInvalid(SupplierData data) {
        assertThrows(ValidationException.class, () -> supplierService.add(data));
    }
}
