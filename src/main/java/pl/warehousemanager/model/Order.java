package pl.warehousemanager.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record Order(long id, String number, DeliveryType deliveryType, OrderStatus status, String customerName,
                    String customerPhone, String shippingAddress, BigDecimal totalAmount, String createdByName,
                    LocalDateTime createdAt, LocalDateTime reservedUntil, LocalDateTime paidAt,
                    LocalDateTime completedAt) {

    public boolean canChangeTo(OrderStatus target) {
        return status.canChangeTo(target, deliveryType);
    }
}
