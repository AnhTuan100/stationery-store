package com.stationery.store.inventory;

import java.util.Objects;
import org.salespointframework.catalog.Catalog;
import org.salespointframework.catalog.Product;
import org.salespointframework.core.DataInitializer;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Seeds default inventory quantities for catalog products in the {@code demo} profile
 * using Salespoint's {@link DataInitializer} mechanism.
 *
 * <p>Restricted to {@code @Profile("demo")} so shared databases are never mutated on
 * normal startup, and delegates to {@link InventoryService#importStock} so every
 * seeded quantity is recorded in {@link StockImportRecord} history.
 */
@Component
@Profile("demo")
@Order(20)
public class InventoryDataInitializer implements DataInitializer {

    static final long DEFAULT_INITIAL_STOCK = 20L;
    static final String DEMO_ACTOR = "demo-initializer";
    static final String DEMO_NOTE = "Khởi tạo tồn kho mẫu trình diễn";

    private final InventoryService inventoryService;
    private final Catalog<Product> catalog;

    public InventoryDataInitializer(InventoryService inventoryService, Catalog<Product> catalog) {
        this.inventoryService = Objects.requireNonNull(inventoryService, "inventoryService must not be null");
        this.catalog = Objects.requireNonNull(catalog, "catalog must not be null");
    }

    @Override
    public void initialize() {
        catalog.findAll().forEach(product -> {
            if (inventoryService.findByProductId(product.getId()).isEmpty()) {
                inventoryService.importStock(product, DEFAULT_INITIAL_STOCK, DEMO_ACTOR, DEMO_NOTE);
            }
        });
    }
}
