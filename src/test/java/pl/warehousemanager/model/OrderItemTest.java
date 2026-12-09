package pl.warehousemanager.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OrderItemTest {

    @Test
    void valueAndTotalAreExactToTheGrosz() {
        OrderItem headphones = new OrderItem(1, "AU-002", "Słuchawki bezprzewodowe", 3, new BigDecimal("19.99"));
        OrderItem cable = new OrderItem(2, "TV-004", "Kabel HDMI", 1, new BigDecimal("0.01"));

        assertEquals(new BigDecimal("59.97"), headphones.value());
        assertEquals(new BigDecimal("59.98"), OrderItem.total(List.of(headphones, cable)));
    }

    @Test
    void totalOfNoItemsIsZero() {
        assertEquals(BigDecimal.ZERO, OrderItem.total(List.of()));
    }
}
