package com.stationery.store.order;

import com.stationery.store.inventory.InsufficientStockException;
import com.stationery.store.inventory.InvalidQuantityException;
import com.stationery.store.inventory.InventoryService;
import com.stationery.store.product.ProductNotFoundException;
import com.stationery.store.product.ProductService;
import java.util.Objects;
import javax.money.MonetaryAmount;
import org.javamoney.moneta.Money;
import org.salespointframework.catalog.Catalog;
import org.salespointframework.catalog.Product;
import org.salespointframework.catalog.Product.ProductIdentifier;
import org.salespointframework.order.Cart;
import org.salespointframework.order.CartItem;
import org.salespointframework.quantity.Quantity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service for manipulating Salespoint {@link Cart} instances
 * and computing cart totals on the server (FR-07, FR-08).
 */
@Service
@Transactional(readOnly = true)
public class CartService {

    public static final MonetaryAmount ZERO_VND = Money.of(0, "VND");

    private final Catalog<Product> catalog;
    private final ProductService productService;
    private final InventoryService inventoryService;

    public CartService(
            Catalog<Product> catalog,
            ProductService productService,
            InventoryService inventoryService) {
        this.catalog = Objects.requireNonNull(catalog, "catalog must not be null");
        this.productService = Objects.requireNonNull(productService, "productService must not be null");
        this.inventoryService = Objects.requireNonNull(inventoryService, "inventoryService must not be null");
    }

    /**
     * Adds a positive quantity of an active product to the cart after checking available stock.
     */
    public CartItem addItem(Cart cart, ProductIdentifier productId, long quantity) {
        Objects.requireNonNull(cart, "cart must not be null");
        Objects.requireNonNull(productId, "productId must not be null");
        requirePositiveQuantity(quantity);

        Product product = findActiveProduct(productId);
        long currentInCart = currentQuantityInCart(cart, productId);
        long newTotalQuantity = addExactQuantity(currentInCart, quantity);
        ensureStockAvailable(productId, newTotalQuantity);

        return cart.addOrUpdateItem(product, Quantity.of(quantity))
                .orElseThrow(() -> new IllegalStateException("Không thể thêm sản phẩm vào giỏ hàng."));
    }

    /**
     * Replaces the quantity of an existing cart line with a new positive integer.
     * Refreshes product information from {@link Catalog} so prices remain authoritative.
     */
    public CartItem updateItemQuantity(Cart cart, String cartItemId, long newQuantity) {
        Objects.requireNonNull(cart, "cart must not be null");
        Objects.requireNonNull(cartItemId, "cartItemId must not be null");
        requirePositiveQuantity(newQuantity);

        CartItem existing = cart.getItem(cartItemId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy sản phẩm trong giỏ hàng."));
        ProductIdentifier productId = existing.getProduct().getId();

        Product freshProduct = findActiveProduct(productId);
        ensureStockAvailable(productId, newQuantity);

        cart.removeItem(cartItemId);
        return cart.addOrUpdateItem(freshProduct, Quantity.of(newQuantity))
                .orElseThrow(() -> new IllegalStateException("Không thể cập nhật số lượng trong giỏ hàng."));
    }

    /**
     * Removes a single line item from the cart.
     */
    public void removeItem(Cart cart, String cartItemId) {
        Objects.requireNonNull(cart, "cart must not be null");
        Objects.requireNonNull(cartItemId, "cartItemId must not be null");
        cart.removeItem(cartItemId);
    }

    /**
     * Calculates the total amount of the cart in VND directly from its lines on the server (FR-08).
     * Avoids Salespoint's default EUR zero total when the cart is empty.
     */
    public MonetaryAmount calculateTotal(Cart cart) {
        if (cart == null || cart.isEmpty()) {
            return ZERO_VND;
        }
        return cart.stream()
                .map(CartItem::getPrice)
                .reduce(ZERO_VND, MonetaryAmount::add);
    }

    /**
     * Clears all items from the cart.
     */
    public void clear(Cart cart) {
        Objects.requireNonNull(cart, "cart must not be null");
        cart.clear();
    }

    private Product findActiveProduct(ProductIdentifier productId) {
        Product product = catalog.findById(productId)
                .orElseThrow(ProductNotFoundException::new);
        if (!productService.isAvailableForSale(productId)) {
            throw new ProductDiscontinuedException(productId, product.getName());
        }
        return product;
    }

    private long currentQuantityInCart(Cart cart, ProductIdentifier productId) {
        return cart.stream()
                .filter(item -> item.getProduct().getId().equals(productId))
                .mapToLong(item -> item.getQuantity().getAmount().longValueExact())
                .sum();
    }

    private void ensureStockAvailable(ProductIdentifier productId, long requestedQuantity) {
        long available = inventoryService.getCurrentQuantity(productId).getAmount().longValueExact();
        if (available < requestedQuantity) {
            throw new InsufficientStockException(productId, requestedQuantity, available);
        }
    }

    private void requirePositiveQuantity(long quantity) {
        if (quantity <= 0) {
            throw new InvalidQuantityException("Số lượng sản phẩm phải là số nguyên dương: " + quantity);
        }
    }

    private long addExactQuantity(long a, long b) {
        try {
            return Math.addExact(a, b);
        } catch (ArithmeticException ex) {
            throw new InvalidQuantityException("Số lượng sản phẩm vượt quá giới hạn cho phép.");
        }
    }
}