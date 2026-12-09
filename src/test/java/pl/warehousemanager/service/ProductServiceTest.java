package pl.warehousemanager.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pl.warehousemanager.exception.AuthorizationException;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.DictionaryItem;
import pl.warehousemanager.model.DictionaryType;
import pl.warehousemanager.model.Product;
import pl.warehousemanager.model.ProductData;
import pl.warehousemanager.model.ProductFilter;
import pl.warehousemanager.model.Role;
import pl.warehousemanager.model.User;
import pl.warehousemanager.repository.DictionaryRepository;
import pl.warehousemanager.repository.ProductRepository;
import pl.warehousemanager.testsupport.TestTransactions;

import java.math.BigDecimal;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ProductServiceTest {

    private static final User ADMIN = new User(1, "admin", "Główny administrator", Role.ADMIN, true, null);
    private static final User EMPLOYEE = new User(2, "jkowalski", "Jan Kowalski", Role.EMPLOYEE, true, null);
    private static final ProductData REMOTE = data("TV-004", "Pilot uniwersalny", 1L, 1L, "15.00", "24.99", 3);
    private static final Product STORED_REMOTE = new Product(11, "TV-004", "Pilot uniwersalny", 1, "Telewizory",
            1, "Visiona", new BigDecimal("15.00"), new BigDecimal("24.99"), 0, 0, 3, true);

    private final ProductRepository products = mock(ProductRepository.class);
    private final DictionaryRepository dictionaries = mock(DictionaryRepository.class);
    private final SessionContext session = new SessionContext();
    private ProductService productService;

    @BeforeEach
    void setUp() throws SQLException {
        productService = new ProductService(TestTransactions.withMockedConnection(), products, dictionaries, session);
        session.start(ADMIN);
        when(dictionaries.findById(any(), eq(DictionaryType.CATEGORY), eq(1L)))
                .thenReturn(Optional.of(new DictionaryItem(1, "Telewizory", true)));
        when(dictionaries.findById(any(), eq(DictionaryType.MANUFACTURER), eq(1L)))
                .thenReturn(Optional.of(new DictionaryItem(1, "Visiona", true)));
        when(products.findById(any(), eq(11L))).thenReturn(Optional.of(STORED_REMOTE));
    }

    @Test
    void employeeCanBrowseButNotEditCatalog() throws SQLException {
        session.start(EMPLOYEE);
        when(products.search(any(), eq(ProductFilter.ALL))).thenReturn(List.of(STORED_REMOTE));

        assertEquals(List.of(STORED_REMOTE), productService.search(ProductFilter.ALL));
        assertThrows(AuthorizationException.class, () -> productService.add(REMOTE));
        assertThrows(AuthorizationException.class, () -> productService.update(11, REMOTE));
        assertThrows(AuthorizationException.class, () -> productService.setActive(11, false));
        verify(products, never()).insert(any(), any());
        verify(products, never()).update(any(), anyLong(), any());
        verify(products, never()).updateActive(any(), anyLong(), anyBoolean());
    }

    @Test
    void loggedOutUserCannotBrowseCatalog() {
        session.clear();

        assertThrows(AuthorizationException.class, () -> productService.search(ProductFilter.ALL));
        verifyNoInteractions(products);
    }

    @Test
    void addTrimsTextAndStoresProduct() throws SQLException {
        when(products.insert(any(), any())).thenReturn(11L);

        assertEquals(STORED_REMOTE,
                productService.add(data(" TV-004 ", " Pilot uniwersalny ", 1L, 1L, "15.00", "24.99", 3)));
        verify(products).insert(any(), eq(REMOTE));
    }

    @Test
    void addRejectsInvalidData() {
        assertInvalid(data(" ", "Pilot uniwersalny", 1L, 1L, "15.00", "24.99", 3));
        assertInvalid(data("TV 004", "Pilot uniwersalny", 1L, 1L, "15.00", "24.99", 3));
        assertInvalid(data("T".repeat(51), "Pilot uniwersalny", 1L, 1L, "15.00", "24.99", 3));
        assertInvalid(data("TV-004", " ", 1L, 1L, "15.00", "24.99", 3));
        assertInvalid(data("TV-004", "Pilot uniwersalny", null, 1L, "15.00", "24.99", 3));
        assertInvalid(data("TV-004", "Pilot uniwersalny", 1L, null, "15.00", "24.99", 3));
        assertInvalid(data("TV-004", "Pilot uniwersalny", 1L, 1L, null, "24.99", 3));
        assertInvalid(data("TV-004", "Pilot uniwersalny", 1L, 1L, "15.00", "0", 3));
        assertInvalid(data("TV-004", "Pilot uniwersalny", 1L, 1L, "-1.00", "24.99", 3));
        assertInvalid(data("TV-004", "Pilot uniwersalny", 1L, 1L, "15.001", "24.99", 3));
        assertInvalid(data("TV-004", "Pilot uniwersalny", 1L, 1L, "15.00", "24.99", -1));
        verifyNoInteractions(products);
    }

    @Test
    void addRejectsInactiveOrMissingCategoryAndManufacturer() throws SQLException {
        when(dictionaries.findById(any(), eq(DictionaryType.CATEGORY), eq(4L)))
                .thenReturn(Optional.of(new DictionaryItem(4, "Duże AGD", false)));

        assertInvalid(data("TV-004", "Pilot uniwersalny", 4L, 1L, "15.00", "24.99", 3));
        assertInvalid(data("TV-004", "Pilot uniwersalny", 1L, 9L, "15.00", "24.99", 3));
        verify(products, never()).insert(any(), any());
    }

    @Test
    void addRejectsTakenSku() throws SQLException {
        when(products.existsBySku(any(), eq("TV-001"), eq(0L))).thenReturn(true);

        assertInvalid(data("TV-001", "Pilot uniwersalny", 1L, 1L, "15.00", "24.99", 3));
        verify(products, never()).insert(any(), any());
    }

    @Test
    void addTurnsDuplicateKeyErrorIntoValidationError() throws SQLException {
        when(products.insert(any(), any())).thenThrow(new SQLException("Duplicate entry", "23000", 1062));

        assertInvalid(REMOTE);
    }

    @Test
    void updateComparesSkuOnlyWithOtherProducts() throws SQLException {
        assertEquals(STORED_REMOTE, productService.update(11, REMOTE));

        verify(products).existsBySku(any(), eq("TV-004"), eq(11L));
        verify(products).update(any(), eq(11L), eq(REMOTE));
    }

    @Test
    void updateOfMissingProductIsRejected() throws SQLException {
        assertThrows(ValidationException.class, () -> productService.update(12, REMOTE));
        verify(products, never()).update(any(), anyLong(), any());
    }

    private void assertInvalid(ProductData data) {
        assertThrows(ValidationException.class, () -> productService.add(data));
    }

    private static ProductData data(String sku, String name, Long categoryId, Long manufacturerId,
                                    String purchasePrice, String salePrice, int minStock) {
        return new ProductData(sku, name, categoryId, manufacturerId,
                purchasePrice == null ? null : new BigDecimal(purchasePrice),
                salePrice == null ? null : new BigDecimal(salePrice), minStock);
    }
}
