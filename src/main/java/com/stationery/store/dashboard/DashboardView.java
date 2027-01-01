package com.stationery.store.dashboard;

import com.stationery.store.inventory.StockAlertView;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import javax.money.MonetaryAmount;

/** Read-only values for the role-specific dashboard; no additional persistence model. */
public record DashboardView(
        boolean manager,
        LocalDate date,
        long ordersToday,
        MonetaryAmount salesToday,
        long activeProducts,
        long outOfStockCount,
        List<RecentOrder> recentOrders,
        List<StockNotice> outOfStockProducts,
        StockAlertView stockAlerts) {

    public record RecentOrder(String id, LocalDateTime createdAt, MonetaryAmount total) {}

    public record StockNotice(String id, String name) {}
}
