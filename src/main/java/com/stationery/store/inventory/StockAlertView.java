package com.stationery.store.inventory;

import java.util.List;

public record StockAlertView(long threshold, List<Item> items) {
    public long lowStockCount() { return items.stream().filter(item -> item.quantity() > 0).count(); }
    public long outOfStockCount() { return items.stream().filter(item -> item.quantity() <= 0).count(); }
    public boolean isLowStock(String productId) {
        return items.stream().anyMatch(item -> item.id().equals(productId) && item.quantity() > 0);
    }

    public record Item(String id, String name, long quantity) {}
}
