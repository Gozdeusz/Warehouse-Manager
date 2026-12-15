package pl.warehousemanager.model;

import java.math.BigDecimal;
import java.util.List;

/** Figures and recent operations shown on the main panel (REQ 3.6). */
public record DashboardSummary(int activeProducts, int productsBelowMinStock, int ordersAwaitingPayment,
                               BigDecimal revenueToday, List<Order> recentOrders,
                               List<StockMovement> recentMovements) {
}
