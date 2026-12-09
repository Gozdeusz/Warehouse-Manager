package pl.warehousemanager.model;

/** Order life cycle (REQUIREMENTS 3.4). EXPIRED is set by the system when the 24 h reservation ends. */
public enum OrderStatus {
    NEW,
    PAID,
    SHIPPED,
    COMPLETED,
    CANCELLED,
    EXPIRED;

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
