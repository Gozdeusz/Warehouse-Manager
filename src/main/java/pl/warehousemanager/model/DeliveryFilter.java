package pl.warehousemanager.model;

import java.time.LocalDate;

/** Delivery list filters; null means "any". Both dates are inclusive. */
public record DeliveryFilter(Long supplierId, LocalDate from, LocalDate to) {
    public static final DeliveryFilter ALL = new DeliveryFilter(null, null, null);
}
