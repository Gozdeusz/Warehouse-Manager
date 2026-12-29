package pl.warehousemanager.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * A delivery on the delivery list: ordered from the supplier, then received. Its value adds up the items
 * with a purchase price, which is optional, counting the received quantities once the delivery is received;
 * it is null when no item has a price.
 */
public record Delivery(long id, String number, DeliveryStatus status, Supplier supplier, LocalDateTime orderedAt,
                       String orderedByName, LocalDateTime receivedAt, String receivedByName, int itemCount,
                       BigDecimal value) {

    /** Whether the delivery was ordered and not received yet. */
    public boolean awaitsReceipt() {
        return status == DeliveryStatus.ORDERED;
    }
}
