package pl.warehousemanager.model;

import java.math.BigDecimal;

/** Product fields entered by the user. The stock is never edited directly. */
public record ProductData(String sku, String name, Long categoryId, Long manufacturerId, BigDecimal purchasePrice,
                          BigDecimal salePrice, int minStock) {
}
