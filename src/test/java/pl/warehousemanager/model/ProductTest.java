package pl.warehousemanager.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ProductTest {

    @Test
    void availableQuantityIsPhysicalStockMinusActiveReservations() {
        Product product = new Product(5, "AU-002", "Słuchawki bezprzewodowe", 2, "Audio", 2, "Sonitra",
                new BigDecimal("179.00"), new BigDecimal("299.00"), 40, 15, 5, true);

        assertEquals(25, product.availableQuantity());
    }
}
