package pl.warehousemanager.model;

/** How the customer gets the order. */
public enum DeliveryType {
    /** The customer collects the order in the shop. */
    PICKUP,
    /** The order is sent to the customer's address. */
    SHIPPING
}
