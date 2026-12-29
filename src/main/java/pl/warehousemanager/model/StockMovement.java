package pl.warehousemanager.model;

import java.time.LocalDateTime;

/** One change of a product's physical stock, with the order or delivery number it came from. */
public record StockMovement(long id, LocalDateTime createdAt, String sku, String productName, MovementType type,
                            int quantityDelta, String referenceNumber, String userName) {
}
