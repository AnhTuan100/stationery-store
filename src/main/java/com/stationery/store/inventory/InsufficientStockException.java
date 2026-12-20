package com.stationery.store.inventory;

import org.salespointframework.catalog.Product.ProductIdentifier;

/**
 * Thrown when requested quantity exceeds available stock in Salespoint inventory.
 */
public class InsufficientStockException extends RuntimeException {

    private final ProductIdentifier productId;
    private final long requestedQuantity;
    private final long availableQuantity;

    public InsufficientStockException(
            ProductIdentifier productId,
            long requestedQuantity,
            long availableQuantity) {
        super(String.format(
                "Insufficient stock for product %s: requested=%d, available=%d",
                productId, requestedQuantity, availableQuantity));
        this.productId = productId;
        this.requestedQuantity = requestedQuantity;
        this.availableQuantity = availableQuantity;
    }

    public ProductIdentifier getProductId() {
        return productId;
    }

    public long getRequestedQuantity() {
        return requestedQuantity;
    }

    public long getAvailableQuantity() {
        return availableQuantity;
    }
}
