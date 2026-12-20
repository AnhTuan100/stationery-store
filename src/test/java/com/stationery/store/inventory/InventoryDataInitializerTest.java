package com.stationery.store.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.javamoney.moneta.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.salespointframework.catalog.Catalog;
import org.salespointframework.catalog.Product;
import org.salespointframework.inventory.UniqueInventory;
import org.salespointframework.inventory.UniqueInventoryItem;
import org.salespointframework.quantity.Quantity;
import org.springframework.data.util.Streamable;

@ExtendWith(MockitoExtension.class)
class InventoryDataInitializerTest {

    @Mock
    private UniqueInventory<UniqueInventoryItem> uniqueInventory;

    @Mock
    private Catalog<Product> catalog;

    private InventoryDataInitializer initializer;
    private Product notebook;
    private Product pen;

    @BeforeEach
    void setUp() {
        initializer = new InventoryDataInitializer(uniqueInventory, catalog);
        notebook = new Product("Vo 200 trang Thien Long", Money.of(15_000, "VND"));
        pen = new Product("But bi TL-027", Money.of(5_000, "VND"));
    }

    @Test
    void initialize_seedsDefaultStockForUntrackedProductsOnly() {
        UniqueInventoryItem existingPen = new UniqueInventoryItem(pen, Quantity.of(50));
        when(catalog.findAll()).thenReturn(Streamable.of(notebook, pen));
        when(uniqueInventory.findByProduct(notebook)).thenReturn(Optional.empty());
        when(uniqueInventory.findByProduct(pen)).thenReturn(Optional.of(existingPen));

        initializer.initialize();

        ArgumentCaptor<UniqueInventoryItem> captor = ArgumentCaptor.forClass(UniqueInventoryItem.class);
        verify(uniqueInventory, times(1)).save(captor.capture());
        assertThat(captor.getValue().getProduct()).isEqualTo(notebook);
        assertThat(captor.getValue().getQuantity())
                .isEqualTo(Quantity.of(InventoryDataInitializer.DEFAULT_INITIAL_STOCK));
    }

    @Test
    void initialize_doesNothingWhenCatalogIsEmpty() {
        when(catalog.findAll()).thenReturn(Streamable.empty());

        initializer.initialize();

        verify(uniqueInventory, never()).save(any());
    }
}
