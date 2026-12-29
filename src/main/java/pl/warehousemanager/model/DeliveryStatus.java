package pl.warehousemanager.model;

/** A delivery is first ordered from the supplier and changes the stock only once it is received. */
public enum DeliveryStatus {
    /** Ordered from the supplier, waiting for the goods. */
    ORDERED,
    /** Counted and received; the stock grew by the received quantities. */
    RECEIVED
}
