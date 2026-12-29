package pl.warehousemanager.model;

/** Why a product's physical stock changed. */
public enum MovementType {
    /** Units received with a delivery. */
    DELIVERY,
    /** Units taken off the stock when an order is paid. */
    ORDER_OUT,
    /** Units returned to the stock when a paid order is cancelled. */
    ORDER_CANCEL_IN
}
