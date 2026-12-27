package com.stationery.store.order;

import org.salespointframework.catalog.Product.ProductIdentifier;

/**
 * Thrown when a product has a missing or non-positive unit price at checkout (Business Rule 3).
 */
public class InvalidProductPriceException extends RuntimeException {

    private final ProductIdentifier productId;
    private final String productName;

    public InvalidProductPriceException(ProductIdentifier productId, String productName) {
        super(String.format("Giá sản phẩm \"%s\" chưa hợp lệ, vui lòng liên hệ quản lý.", productName));
        this.productId = productId;
        this.productName = productName;
    }

    public ProductIdentifier getProductId() {
        return productId;
    }

    public String getProductName() {
        return productName;
    }
}