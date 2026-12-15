package pl.warehousemanager.model;

import java.math.BigDecimal;

/** One item of an order to the supplier (E-40). The purchase price is optional. */
public record DeliveryLine(long productId, int quantity, BigDecimal unitPurchasePrice) {
}
