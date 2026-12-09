package pl.warehousemanager.model;

import java.time.LocalDateTime;

public record StockMovement(long id, LocalDateTime createdAt, String sku, String productName, MovementType type,
                            int quantityDelta, String referenceNumber, String userName) {
}
