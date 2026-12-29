package pl.warehousemanager.model;

/** The quantity of one product of the delivery counted at its receipt. */
public record ReceivedQuantity(long productId, int quantity) {
}
