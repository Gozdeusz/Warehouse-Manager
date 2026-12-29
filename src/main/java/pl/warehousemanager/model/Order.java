package pl.warehousemanager.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** An order with its customer, status, amount and the key dates of its life cycle. */
public record Order(long id, String number, DeliveryType deliveryType, OrderStatus status, String customerName,
                    String customerPhone, String shippingAddress, BigDecimal totalAmount, String createdByName,
                    LocalDateTime createdAt, LocalDateTime reservedUntil, LocalDateTime paidAt,
                    LocalDateTime completedAt) {

    /** Whether the order may move to the status, given its way of delivery. */
    public boolean canChangeTo(OrderStatus target) {
        return status.canChangeTo(target, deliveryType);
    }
}
