package pl.warehousemanager.model;

import java.math.BigDecimal;

/**
 * An item of a delivery (E-40): the received quantity is null until the delivery is received and may then be smaller
 * than the ordered one. The purchase price is optional (REQ 3.3).
 */
public record DeliveryItem(long productId, String sku, String productName, int orderedQuantity,
                           Integer receivedQuantity, BigDecimal unitPurchasePrice) {

    /** Pieces that did not arrive; 0 before the receipt. */
    public int missing() {
        return receivedQuantity == null ? 0 : orderedQuantity - receivedQuantity;
    }

    /** The received quantity, before the receipt the ordered one. */
    public int quantity() {
        return receivedQuantity == null ? orderedQuantity : receivedQuantity;
    }

    /** The value of the quantity; null without a purchase price. */
    public BigDecimal value() {
        return unitPurchasePrice == null ? null : unitPurchasePrice.multiply(BigDecimal.valueOf(quantity()));
    }
}
