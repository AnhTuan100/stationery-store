package com.stationery.store.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.stationery.store.inventory.InsufficientStockException;
import com.stationery.store.inventory.InvalidQuantityException;
import com.stationery.store.inventory.InventoryService;
import com.stationery.store.product.ProductService;
import java.util.Optional;
import org.javamoney.moneta.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.salespointframework.catalog.Catalog;
import org.salespointframework.catalog.Product;
import org.salespointframework.order.Cart;
import org.salespointframework.order.CartItem;
import org.salespointframework.quantity.Quantity;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    @Mock
    private Catalog<Product> catalog;

    @Mock
    private ProductService productService;

    @Mock
    private InventoryService inventoryService;

    private CartService cartService;
    private Cart cart;
    private Product pen;
    private Product notebook;

    @BeforeEach
    void setUp() {
        cartService = new CartService(catalog, productService, inventoryService);
        cart = new Cart();
        pen = new Product("Bút bi Thiên Long TL-027", Money.of(5_000, "VND"));
        notebook = new Product("Vở 200 trang Hồng Hà", Money.of(15_000, "VND"));
    }

    @Test
    void addItem_addsActiveProductsAndCalculatesTotalOnServer() {
        when(catalog.findById(pen.getId())).thenReturn(Optional.of(pen));
        when(catalog.findById(notebook.getId())).thenReturn(Optional.of(notebook));
        when(productService.isAvailableForSale(pen.getId())).thenReturn(true);
        when(productService.isAvailableForSale(notebook.getId())).thenReturn(true);
        when(inventoryService.getCurrentQuantity(pen.getId())).thenReturn(Quantity.of(20));
        when(inventoryService.getCurrentQuantity(notebook.getId())).thenReturn(Quantity.of(10));

        cartService.addItem(cart, pen.getId(), 3);
        cartService.addItem(cart, notebook.getId(), 2);

        assertThat(cart.stream().toList()).hasSize(2);
        assertThat(cartService.calculateTotal(cart)).isEqualTo(Money.of(45_000, "VND"));
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, -1L, -10L})
    void addItem_rejectsNonPositiveQuantity(long invalidQty) {
        assertThatThrownBy(() -> cartService.addItem(cart, pen.getId(), invalidQty))
                .isInstanceOf(InvalidQuantityException.class);
        assertThat(cart.isEmpty()).isTrue();
    }

    @Test
    void addItem_rejectsDiscontinuedProduct() {
        when(catalog.findById(pen.getId())).thenReturn(Optional.of(pen));
        when(productService.isAvailableForSale(pen.getId())).thenReturn(false);

        assertThatThrownBy(() -> cartService.addItem(cart, pen.getId(), 1))
                .isInstanceOf(ProductDiscontinuedException.class);
        assertThat(cart.isEmpty()).isTrue();
    }

    @Test
    void addItem_rejectsCumulativeQuantityExceedingStock() {
        when(catalog.findById(pen.getId())).thenReturn(Optional.of(pen));
        when(productService.isAvailableForSale(pen.getId())).thenReturn(true);
        when(inventoryService.getCurrentQuantity(pen.getId())).thenReturn(Quantity.of(5));

        cartService.addItem(cart, pen.getId(), 3);

        assertThatThrownBy(() -> cartService.addItem(cart, pen.getId(), 3))
                .isInstanceOf(InsufficientStockException.class)
                .satisfies(ex -> {
                    InsufficientStockException ise = (InsufficientStockException) ex;
                    assertThat(ise.getRequestedQuantity()).isEqualTo(6L);
                    assertThat(ise.getAvailableQuantity()).isEqualTo(5L);
                });
    }

    @Test
    void updateItemQuantity_replacesExactQuantityAndRecalculatesTotal() {
        when(catalog.findById(pen.getId())).thenReturn(Optional.of(pen));
        when(productService.isAvailableForSale(pen.getId())).thenReturn(true);
        when(inventoryService.getCurrentQuantity(pen.getId())).thenReturn(Quantity.of(20));

        CartItem added = cartService.addItem(cart, pen.getId(), 2);
        CartItem updated = cartService.updateItemQuantity(cart, added.getId(), 5);

        assertThat(updated.getQuantity()).isEqualTo(Quantity.of(5));
        assertThat(cartService.calculateTotal(cart)).isEqualTo(Money.of(25_000, "VND"));
    }

    @Test
    void updateItemQuantity_preservesCartAndTotalWhenStockIsInsufficient() {
        var item = cart.addOrUpdateItem(pen, Quantity.of(2)).orElseThrow();
        when(catalog.findById(pen.getId())).thenReturn(Optional.of(pen));
        when(productService.isAvailableForSale(pen.getId())).thenReturn(true);
        when(inventoryService.getCurrentQuantity(pen.getId())).thenReturn(Quantity.of(4));

        assertThatThrownBy(() -> cartService.updateItemQuantity(cart, item.getId(), 5))
                .isInstanceOf(InsufficientStockException.class);

        assertThat(cart.getItem(item.getId()).orElseThrow().getQuantity()).isEqualTo(Quantity.of(2));
        assertThat(cartService.calculateTotal(cart)).isEqualTo(Money.of(10_000, "VND"));
    }

    @Test
    void calculateTotal_returnsZeroVndWhenCartIsEmpty() {
        assertThat(cartService.calculateTotal(cart)).isEqualTo(Money.of(0, "VND"));
    }
}
