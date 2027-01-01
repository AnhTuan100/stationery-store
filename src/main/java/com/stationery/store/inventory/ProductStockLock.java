package com.stationery.store.inventory;

import java.util.Collection;
import java.util.Comparator;
import java.util.Objects;
import org.salespointframework.catalog.Product.ProductIdentifier;

/**
 * Coordinates row-level locking on products inside an active database transaction
 * to serialize concurrent stock mutations (imports and checkouts) and prevent lost updates.
 */
public interface ProductStockLock {

    /**
     * Acquires an exclusive lock for the given product within the current transaction.
     */
    void lockProduct(ProductIdentifier productId);

    /**
     * Acquires exclusive locks for all distinct products in deterministic identifier order
     * to avoid deadlocks when concurrent transactions touch overlapping product sets.
     */
    default void lockProductsInOrder(Collection<ProductIdentifier> productIds) {
        Objects.requireNonNull(productIds, "productIds must not be null");
        productIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .sorted(Comparator.comparing(ProductIdentifier::toString))
                .forEach(this::lockProduct);
    }
}
