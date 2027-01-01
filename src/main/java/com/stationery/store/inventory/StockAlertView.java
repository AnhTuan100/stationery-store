package com.stationery.store.inventory;

import java.util.List;
import java.util.Set;

public record StockAlertView(long threshold, List<Item> items, Set<String> discontinuedProductIds) {
    public long lowStockCount() { return items.stream().filter(item -> item.quantity() > 0).count(); }
    public long outOfStockCount() { return items.stream().filter(item -> item.quantity() <= 0).count(); }
    public boolean isLowStock(String productId) {
        return items.stream().anyMatch(item -> item.id().equals(productId) && item.quantity() > 0);
    }

    public boolean isDiscontinued(String productId) {
        return discontinuedProductIds.contains(productId);
    }

    public record Item(String id, String name, long quantity) {}
}
