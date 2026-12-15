package pl.warehousemanager.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Value of the orders completed on one day. */
public record DailyRevenue(LocalDate day, BigDecimal amount) {
}
