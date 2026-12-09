package pl.warehousemanager.model;

import java.math.BigDecimal;

public record Product(long id, String sku, String name, long categoryId, String categoryName, long manufacturerId,
                      String manufacturerName, BigDecimal purchasePrice, BigDecimal salePrice, int physicalStock,
                      int reservedQuantity, int minStock, boolean active) {

    /** Units that can still be sold: physical stock minus active reservations. */
    public int availableQuantity() {
        return physicalStock - reservedQuantity;
    }
}
