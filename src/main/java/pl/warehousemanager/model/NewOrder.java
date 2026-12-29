package pl.warehousemanager.model;

import java.util.List;

/** A new order with all its lines at once. */
public record NewOrder(DeliveryType deliveryType, String customerName, String customerPhone, String shippingAddress,
                       List<OrderLine> lines) {
}
