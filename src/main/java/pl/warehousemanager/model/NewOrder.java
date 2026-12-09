package pl.warehousemanager.model;

import java.util.List;

public record NewOrder(DeliveryType deliveryType, String customerName, String customerPhone, String shippingAddress,
                       List<OrderLine> lines) {
}
