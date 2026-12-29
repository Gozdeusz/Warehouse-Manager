package pl.warehousemanager.model;

import java.math.BigDecimal;
import java.util.Collection;

/** Order line with the unit price fixed when the order was created. */
public record OrderItem(long productId, String sku, String productName, int quantity, BigDecimal unitPrice) {

    /** Quantity times the unit price. */
    public BigDecimal value() {
        return unitPrice.multiply(BigDecimal.valueOf(quantity));
    }

    /** Sum of the values of the items. */
    public static BigDecimal total(Collection<OrderItem> items) {
        return items.stream().map(OrderItem::value).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
