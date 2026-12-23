package com.stationery.store.inventory;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.stationery.store.product.*;
import java.util.List;
import org.javamoney.moneta.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.salespointframework.catalog.Product;
import org.salespointframework.inventory.UniqueInventory;
import org.salespointframework.inventory.UniqueInventoryItem;
import org.salespointframework.quantity.Quantity;
import org.springframework.data.util.Streamable;

@ExtendWith(MockitoExtension.class)
class StockAlertServiceTest {
    @Mock UniqueInventory<UniqueInventoryItem> inventory;
    @Mock ProductService products;
    StockAlertService alerts;
    Product pen;
    ProductDetails details;

    @BeforeEach
    void setUp() {
        alerts = new StockAlertService(inventory, products, 10);
        pen = new Product("Bút bi Thiên Long", Money.of(5000, "VND"));
        details = new ProductDetails(pen.getId(), "Thiên Long", "Cây");
    }

    @Test
    void thresholdIsExclusiveAndZeroIsClassifiedSeparately() {
        var book = new Product("Vở Hồng Hà", Money.of(15000, "VND"));
        var ruler = new Product("Thước", Money.of(8000, "VND"));
        when(products.search("")).thenReturn(List.of(new ProductView(pen, details),
                new ProductView(book, new ProductDetails(book.getId(), "Hồng Hà", "Quyển")),
                new ProductView(ruler, new ProductDetails(ruler.getId(), "Thiên Long", "Cây"))));
        when(inventory.findAll()).thenReturn(Streamable.of(new UniqueInventoryItem(pen, Quantity.of(9)),
                new UniqueInventoryItem(book, Quantity.of(10)), new UniqueInventoryItem(ruler, Quantity.of(0))));
        var result = alerts.current();
        assertThat(result.threshold()).isEqualTo(10);
        assertThat(result.lowStockCount()).isEqualTo(1);
        assertThat(result.outOfStockCount()).isEqualTo(1);
        assertThat(result.items()).extracting(StockAlertView.Item::quantity).containsExactly(0L, 9L);
        assertThat(result.isLowStock(pen.getId().toString())).isTrue();
        assertThat(result.isLowStock(ruler.getId().toString())).isFalse();
    }

    @Test
    void discontinuedProductsDoNotAppear() {
        details.discontinue();
        when(products.search("")).thenReturn(List.of(new ProductView(pen, details)));
        when(inventory.findAll()).thenReturn(Streamable.of(new UniqueInventoryItem(pen, Quantity.of(2))));
        assertThat(alerts.current().items()).isEmpty();
    }

    @Test
    void readsCurrentSalespointQuantityAfterImportAndSaleWithoutCachedAlerts() {
        var item = new UniqueInventoryItem(pen, Quantity.of(9));
        when(products.search("")).thenReturn(List.of(new ProductView(pen, details)));
        when(inventory.findAll()).thenReturn(Streamable.of(item));
        assertThat(alerts.current().items()).hasSize(1);
        item.increaseQuantity(Quantity.of(1));
        assertThat(alerts.current().items()).isEmpty();
        item.decreaseQuantity(Quantity.of(1));
        assertThat(alerts.current().items()).hasSize(1);
    }

    @Test
    void sharedRequestValuesDoNotTriggerAnotherDatabaseRead() {
        var item = new UniqueInventoryItem(pen, Quantity.of(9));
        var result = alerts.from(List.of(item), List.of(new ProductView(pen, details)));
        assertThat(result.items()).extracting(StockAlertView.Item::quantity).containsExactly(9L);
        verifyNoInteractions(inventory, products);
    }

    @Test
    void nonPositiveThresholdIsRejected() {
        assertThatThrownBy(() -> new StockAlertService(inventory, products, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
