package pl.warehousemanager.model;

import java.math.BigDecimal;
import java.util.Collection;

/** Order line with the unit price fixed when the order was created. */
public record OrderItem(long productId, String sku, String productName, int quantity, BigDecimal unitPrice) {

    public BigDecimal value() {
        return unitPrice.multiply(BigDecimal.valueOf(quantity));
    }

    public static BigDecimal total(Collection<OrderItem> items) {
        return items.stream().map(OrderItem::value).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
