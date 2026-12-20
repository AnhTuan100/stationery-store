package com.stationery.store.inventory;

import java.util.Objects;
import org.salespointframework.catalog.Catalog;
import org.salespointframework.catalog.Product;
import org.salespointframework.core.DataInitializer;
import org.salespointframework.inventory.UniqueInventory;
import org.salespointframework.inventory.UniqueInventoryItem;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Seeds default inventory quantities for catalog products on startup using
 * Salespoint's {@link DataInitializer} mechanism.
 *
 * <p>Runs after catalog initialization ({@code @Order(20)}) and only creates
 * {@link UniqueInventoryItem} entries for products that are not yet tracked,
 * preserving existing stock across restarts.
 */
@Component
@Order(20)
public class InventoryDataInitializer implements DataInitializer {

    static final long DEFAULT_INITIAL_STOCK = 20L;

    private final UniqueInventory<UniqueInventoryItem> uniqueInventory;
    private final Catalog<Product> catalog;

    public InventoryDataInitializer(
            UniqueInventory<UniqueInventoryItem> uniqueInventory,
            Catalog<Product> catalog) {
        this.uniqueInventory = Objects.requireNonNull(uniqueInventory, "uniqueInventory must not be null");
        this.catalog = Objects.requireNonNull(catalog, "catalog must not be null");
    }

    @Override
    public void initialize() {
        catalog.findAll().forEach(product -> {
            if (uniqueInventory.findByProduct(product).isEmpty()) {
                uniqueInventory.save(new UniqueInventoryItem(
                        product, product.createQuantity(DEFAULT_INITIAL_STOCK)));
            }
        });
    }
}
