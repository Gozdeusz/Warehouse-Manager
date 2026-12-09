package pl.warehousemanager.model;

/** Line of a new order as entered in the form; the price is taken from the catalog when the order is saved. */
public record OrderLine(long productId, int quantity) {
}
