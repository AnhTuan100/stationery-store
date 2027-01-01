package com.stationery.store.inventory;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.Objects;
import org.hibernate.Locking;
import org.hibernate.jpa.HibernateHints;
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
        // JPQL keeps eager category loading out of the locking SELECT. Direct find()
        // adds an outer join, triggering unsupported follow-on locking for the ID.
        entityManager.createQuery("select product from Product product where product.id = :productId", Product.class)
                .setParameter("productId", productId)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .setHint(HibernateHints.HINT_FOLLOW_ON_STRATEGY, Locking.FollowOn.DISALLOW)
                .getResultList();
    }
}
