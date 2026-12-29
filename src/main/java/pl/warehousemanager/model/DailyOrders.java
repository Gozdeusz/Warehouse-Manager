package pl.warehousemanager.model;

import java.time.LocalDate;

/** Orders created on one day, by way of delivery. */
public record DailyOrders(LocalDate day, int pickup, int shipping) {

    /** All orders of the day. */
    public int total() {
        return pickup + shipping;
    }
}
