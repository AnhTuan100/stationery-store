package com.stationery.store.inventory;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.Objects;
import org.salespointframework.catalog.Product;
import org.salespointframework.catalog.Product.ProductIdentifier;
import org.springframework.stereotype.Component;

/**
 * JPA implementation of {@link ProductStockLock} using {@link LockModeType#PESSIMISTIC_WRITE}
 * ({@code SELECT ... FOR UPDATE} on PostgreSQL) on the {@link Product} row.
 *
 * <p>Locking the {@code Product} row serializes concurrent imports and sales for the same
 * product even before its first {@code UniqueInventoryItem} row exists.
 */
@Component
public class JpaProductStockLock implements ProductStockLock {

    private final EntityManager entityManager;

    public JpaProductStockLock(EntityManager entityManager) {
        this.entityManager = Objects.requireNonNull(entityManager, "entityManager must not be null");
    }

    @Override
    public void lockProduct(ProductIdentifier productId) {
        Objects.requireNonNull(productId, "productId must not be null");
        entityManager.find(Product.class, productId, LockModeType.PESSIMISTIC_WRITE);
    }
}
