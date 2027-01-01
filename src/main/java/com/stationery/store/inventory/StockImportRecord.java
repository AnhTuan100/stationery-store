package com.stationery.store.inventory;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.Objects;
import org.salespointframework.catalog.Product.ProductIdentifier;

/**
 * Audit record for each stock import operation (FR-06).
 * Keeps product identifier and name snapshot so import history remains traceable
 * even if product details change later.
 */
@Entity
@Table(name = "stock_import_records")
public class StockImportRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String productId;

    @Column(nullable = false)
    private String productName;

    @Column(nullable = false)
    private long quantityAdded;

    @Column(nullable = false)
    private long stockBefore;

    @Column(nullable = false)
    private long stockAfter;

    @Column(nullable = false)
    private String importedBy;

    @Column(length = 500)
    private String note;

    @Column(nullable = false)
    private LocalDateTime importedAt;

    protected StockImportRecord() {
    }

    public StockImportRecord(
            ProductIdentifier productId,
            String productName,
            long quantityAdded,
            long stockBefore,
            long stockAfter,
            String importedBy,
            String note,
            LocalDateTime importedAt) {
        this.productId = Objects.requireNonNull(productId, "productId must not be null").toString();
        this.productName = Objects.requireNonNull(productName, "productName must not be null");
        if (quantityAdded <= 0) {
            throw new InvalidQuantityException("Import quantity must be positive: " + quantityAdded);
        }
        if (stockBefore < 0 || stockAfter < stockBefore) {
            throw new IllegalArgumentException("Invalid stock transition: " + stockBefore + " -> " + stockAfter);
        }
        this.quantityAdded = quantityAdded;
        this.stockBefore = stockBefore;
        this.stockAfter = stockAfter;
        this.importedBy = (importedBy == null || importedBy.isBlank()) ? "system" : importedBy.trim();
        this.note = (note == null || note.isBlank()) ? null : note.trim();
        this.importedAt = Objects.requireNonNull(importedAt, "importedAt must not be null");
    }

    public Long getId() {
        return id;
    }

    public String getProductId() {
        return productId;
    }

    public String getProductName() {
        return productName;
    }

    public long getQuantityAdded() {
        return quantityAdded;
    }

    public long getStockBefore() {
        return stockBefore;
    }

    public long getStockAfter() {
        return stockAfter;
    }

    public String getImportedBy() {
        return importedBy;
    }

    public String getNote() {
        return note;
    }

    public LocalDateTime getImportedAt() {
        return importedAt;
    }
}
