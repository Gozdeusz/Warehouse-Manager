package pl.warehousemanager.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderStatusTest {

    @ParameterizedTest
    @CsvSource({
            "NEW, PAID, PICKUP",
            "NEW, CANCELLED, SHIPPING",
            "NEW, EXPIRED, PICKUP",
            "PAID, CANCELLED, PICKUP",
            "PAID, SHIPPED, SHIPPING",
            "PAID, COMPLETED, PICKUP",
            "SHIPPED, COMPLETED, SHIPPING"})
    void allowsTransitionsOfOrderLifecycle(OrderStatus from, OrderStatus to, DeliveryType deliveryType) {
        assertTrue(from.canChangeTo(to, deliveryType));
    }

    @ParameterizedTest
    @CsvSource({
            "NEW, SHIPPED, SHIPPING",
            "NEW, COMPLETED, PICKUP",
            "PAID, PAID, PICKUP",
            "PAID, SHIPPED, PICKUP",
            "PAID, COMPLETED, SHIPPING",
            "PAID, EXPIRED, SHIPPING",
            "SHIPPED, CANCELLED, SHIPPING",
            "SHIPPED, SHIPPED, SHIPPING"})
    void rejectsOtherTransitions(OrderStatus from, OrderStatus to, DeliveryType deliveryType) {
        assertFalse(from.canChangeTo(to, deliveryType));
    }

    @Test
    void finishedOrderCannotChangeAnymore() {
        for (OrderStatus from : List.of(OrderStatus.COMPLETED, OrderStatus.CANCELLED, OrderStatus.EXPIRED)) {
            for (OrderStatus to : OrderStatus.values()) {
                for (DeliveryType deliveryType : DeliveryType.values()) {
                    assertFalse(from.canChangeTo(to, deliveryType), from + " -> " + to);
                }
            }
        }
    }
}
