package pl.warehousemanager.model;

import java.math.BigDecimal;

/** One delivery item. The purchase price is optional. */
public record DeliveryLine(long productId, int quantity, BigDecimal unitPurchasePrice) {
}
