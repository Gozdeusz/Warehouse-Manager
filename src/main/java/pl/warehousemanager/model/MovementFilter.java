package pl.warehousemanager.model;

import java.time.LocalDate;

/** Stock history filters; null means "any". Both dates are inclusive. */
public record MovementFilter(Long productId, MovementType type, LocalDate from, LocalDate to) {

    public static final MovementFilter ALL = new MovementFilter(null, null, null, null);
}
