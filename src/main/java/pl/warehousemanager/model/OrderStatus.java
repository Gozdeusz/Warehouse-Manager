package pl.warehousemanager.model;

/** Order life cycle. EXPIRED is set by the system when the 24 h reservation ends. */
public enum OrderStatus {
    /** Created and awaiting payment; its units are reserved for 24 hours. */
    NEW,
    /** Paid; its units were taken off the stock. */
    PAID,
    /** Sent to the customer (shipping only). */
    SHIPPED,
    /** Handed over to the customer; counted in the revenue. */
    COMPLETED,
    /** Cancelled; its units are available again. */
    CANCELLED,
    /** Not paid within 24 hours; its reservation has ended. */
    EXPIRED;

    /** Allowed transitions: a shipped order is completed after it was sent, a pickup order right after payment. */
    public boolean canChangeTo(OrderStatus target, DeliveryType deliveryType) {
        return switch (this) {
            case NEW -> target == PAID || target == CANCELLED || target == EXPIRED;
            case PAID -> target == CANCELLED
                    || target == SHIPPED && deliveryType == DeliveryType.SHIPPING
                    || target == COMPLETED && deliveryType == DeliveryType.PICKUP;
            case SHIPPED -> target == COMPLETED;
            case COMPLETED, CANCELLED, EXPIRED -> false;
        };
    }
}
