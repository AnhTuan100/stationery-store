package com.stationery.store.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.javamoney.moneta.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.salespointframework.catalog.Catalog;
import org.salespointframework.catalog.Product;
import org.salespointframework.inventory.UniqueInventoryItem;
import org.salespointframework.quantity.Quantity;
import org.springframework.context.annotation.Profile;
import org.springframework.data.util.Streamable;

@ExtendWith(MockitoExtension.class)
class InventoryDataInitializerTest {

    @Mock
    private InventoryService inventoryService;

    @Mock
    private Catalog<Product> catalog;

    private InventoryDataInitializer initializer;
    private Product notebook;
    private Product pen;

    @BeforeEach
    void setUp() {
        initializer = new InventoryDataInitializer(inventoryService, catalog);
        notebook = new Product("Vo 200 trang Thien Long", Money.of(15_000, "VND"));
        pen = new Product("But bi TL-027", Money.of(5_000, "VND"));
    }

    @Test
    void initializerIsRestrictedToDemoProfile() {
        Profile profile = InventoryDataInitializer.class.getAnnotation(Profile.class);

        assertThat(profile).isNotNull();
        assertThat(profile.value()).containsExactly("demo");
    }

    @Test
    void initialize_importsDefaultStockWithAuditHistoryForUntrackedProductsOnly() {
        UniqueInventoryItem existingPen = new UniqueInventoryItem(pen, Quantity.of(50));
        when(catalog.findAll()).thenReturn(Streamable.of(notebook, pen));
        when(inventoryService.findByProductId(notebook.getId())).thenReturn(Optional.empty());
        when(inventoryService.findByProductId(pen.getId())).thenReturn(Optional.of(existingPen));

        initializer.initialize();

        verify(inventoryService).importStock(
                notebook,
                InventoryDataInitializer.DEFAULT_INITIAL_STOCK,
                InventoryDataInitializer.DEMO_ACTOR,
                InventoryDataInitializer.DEMO_NOTE);
        verify(inventoryService, never()).importStock(
                org.mockito.ArgumentMatchers.eq(pen), anyLong(), any(), any());
    }

    @Test
    void initialize_doesNothingWhenCatalogIsEmpty() {
        when(catalog.findAll()).thenReturn(Streamable.empty());

        initializer.initialize();

        verify(inventoryService, never()).importStock(any(), anyLong(), any(), any());
    }
}
