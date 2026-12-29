package pl.warehousemanager.model;

import java.math.BigDecimal;

/**
 * A catalog product with its prices and stock: the physical units, the units reserved by unpaid orders and the minimum
 * below which it is reported.
 */
public record Product(long id, String sku, String name, long categoryId, String categoryName, long manufacturerId,
                      String manufacturerName, BigDecimal purchasePrice, BigDecimal salePrice, int physicalStock,
                      int reservedQuantity, int minStock, boolean active) {

    /** Units that can still be sold: physical stock minus active reservations. */
    public int availableQuantity() {
        return physicalStock - reservedQuantity;
    }
}
