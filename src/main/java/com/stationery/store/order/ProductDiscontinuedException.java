package com.stationery.store.order;

import org.salespointframework.catalog.Product.ProductIdentifier;

/**
 * Thrown when a staff member attempts to add or sell a discontinued product (Business Rule 2).
 */
public class ProductDiscontinuedException extends RuntimeException {

    private final ProductIdentifier productId;
    private final String productName;

    public ProductDiscontinuedException(ProductIdentifier productId, String productName) {
        super(String.format("Sản phẩm \"%s\" đã ngừng kinh doanh và không thể bán.", productName));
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