package pl.warehousemanager.model;

import java.math.BigDecimal;

/** One item of an order to the supplier. The purchase price is optional. */
public record DeliveryLine(long productId, int quantity, BigDecimal unitPurchasePrice) {
}
