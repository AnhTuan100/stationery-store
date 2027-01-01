package com.stationery.store.product;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.salespointframework.catalog.Product.ProductIdentifier;

@Entity
@Table(name = "stationery_product_details")
public class ProductDetails {

    @Id
    private String productId;

    @Column(nullable = false)
    private String brand;

    @Column(nullable = false)
    private String unit;

    @Column(nullable = false)
    private boolean active;

    protected ProductDetails() {
    }

    public ProductDetails(ProductIdentifier productId, String brand, String unit) {
        this.productId = productId.toString();
        this.brand = brand;
        this.unit = unit;
        this.active = true;
    }

    public void update(String brand, String unit) {
        this.brand = brand;
        this.unit = unit;
    }

    public void reactivate() {
        this.active = true;
    }

    public void discontinue() {
        this.active = false;
    }

    public String getProductId() { return productId; }
    public String getBrand() { return brand; }
    public String getUnit() { return unit; }
    public boolean isActive() { return active; }
}
