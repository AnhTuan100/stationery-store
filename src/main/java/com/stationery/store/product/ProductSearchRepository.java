package com.stationery.store.product;

import org.salespointframework.catalog.Product;
import org.salespointframework.catalog.Product.ProductIdentifier;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface ProductSearchRepository extends Repository<Product, ProductIdentifier> {

    @Query("""
            select p from Product p
            where lower(p.name) like :pattern escape '!'
               or lower(p.id.productId) like :pattern escape '!'
            """)
    Slice<Product> search(@Param("pattern") String pattern, Pageable pageable);
}
