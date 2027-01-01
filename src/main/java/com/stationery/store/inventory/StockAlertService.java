package com.stationery.store.inventory;

import com.stationery.store.product.ProductService;
import com.stationery.store.product.ProductView;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import org.salespointframework.inventory.UniqueInventory;
import org.salespointframework.inventory.UniqueInventoryItem;
import org.salespointframework.quantity.Quantity;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** EX-03: uses the same threshold and quantity comparison as Salespoint's StockShort event. */
@Service
@Transactional(readOnly = true)
public class StockAlertService {
    private final UniqueInventory<UniqueInventoryItem> inventory;
    private final ProductService products;
    private final Quantity threshold;

    public StockAlertService(UniqueInventory<UniqueInventoryItem> inventory, ProductService products,
            @Value("${salespoint.inventory.restock-threshold:10}") long threshold) {
        if (threshold <= 0) throw new IllegalArgumentException("Ngưỡng cảnh báo phải lớn hơn 0.");
        this.inventory = inventory;
        this.products = products;
        this.threshold = Quantity.of(threshold);
    }

    public StockAlertView current() {
        return forItems(inventory.findAll().toList());
    }

    public StockAlertView forItems(List<UniqueInventoryItem> items) {
        return from(items, products.search(""));
    }

    /** Reuses values loaded within this request; never caches stock between requests. */
    public StockAlertView from(List<UniqueInventoryItem> items, List<ProductView> productViews) {
        var activeIds = productViews.stream().filter(view -> view.details().isActive())
                .map(view -> view.product().getId()).collect(Collectors.toSet());
        var alerts = items.stream()
                .filter(item -> activeIds.contains(item.getProduct().getId()))
                .filter(item -> !item.hasSufficientQuantity(threshold))
                .map(item -> new StockAlertView.Item(item.getProduct().getId().toString(),
                        item.getProduct().getName(), item.getQuantity().getAmount().longValueExact()))
                .sorted(Comparator.comparingLong(StockAlertView.Item::quantity)
                        .thenComparing(StockAlertView.Item::name))
                .toList();
        var discontinuedIds = productViews.stream().filter(view -> !view.details().isActive())
                .map(view -> view.product().getId().toString()).collect(Collectors.toUnmodifiableSet());
        return new StockAlertView(threshold.getAmount().longValueExact(), alerts, discontinuedIds);
    }
}
