package com.stationery.store.inventory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.salespointframework.catalog.Product;
import org.salespointframework.catalog.Product.ProductIdentifier;
import org.salespointframework.inventory.UniqueInventory;
import org.salespointframework.inventory.UniqueInventoryItem;
import org.salespointframework.order.Order;
import org.salespointframework.order.OrderLine;
import org.salespointframework.quantity.Quantity;
import org.salespointframework.time.BusinessTime;
import org.springframework.data.util.Streamable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service for stationery inventory queries, stock imports (FR-05, FR-06),
 * and pre-checkout stock availability verification (FR-09).
 *
 * <p>Delegates stock persistence directly to Salespoint's {@link UniqueInventory}.
 * For order completion (FR-11), Salespoint's built-in {@code InventoryOrderEventListener}
 * automatically verifies and reduces stock when {@code OrderManagement.completeOrder(order)}
 * succeeds, and aborts via {@code OrderCompletionFailure} without reducing stock on shortage.
 * This service intentionally avoids a second manual deduction during order completion to
 * prevent double stock reduction.
 */
@Service
@Transactional(readOnly = true)
public class InventoryService {

    private final UniqueInventory<UniqueInventoryItem> uniqueInventory;
    private final StockImportRecordRepository importRecordRepository;
    private final BusinessTime businessTime;
    private final ProductStockLock productStockLock;

    public InventoryService(
            UniqueInventory<UniqueInventoryItem> uniqueInventory,
            StockImportRecordRepository importRecordRepository,
            BusinessTime businessTime,
            ProductStockLock productStockLock) {
        this.uniqueInventory = Objects.requireNonNull(uniqueInventory, "uniqueInventory must not be null");
        this.importRecordRepository = Objects.requireNonNull(
                importRecordRepository, "importRecordRepository must not be null");
        this.businessTime = Objects.requireNonNull(businessTime, "businessTime must not be null");
        this.productStockLock = Objects.requireNonNull(productStockLock, "productStockLock must not be null");
    }

    /**
     * Returns all tracked inventory items from Salespoint {@link UniqueInventory} (FR-05).
     */
    public Streamable<UniqueInventoryItem> findAllItems() {
        return uniqueInventory.findAll();
    }

    /**
     * Finds the inventory item for a given product identifier (FR-05).
     */
    public Optional<UniqueInventoryItem> findByProductId(ProductIdentifier productId) {
        Objects.requireNonNull(productId, "productId must not be null");
        return uniqueInventory.findByProductIdentifier(productId);
    }

    /**
     * Returns current stock quantity for a product, or {@link Quantity#NONE} if not yet stocked.
     */
    public Quantity getCurrentQuantity(ProductIdentifier productId) {
        return findByProductId(productId)
                .map(UniqueInventoryItem::getQuantity)
                .orElse(Quantity.NONE);
    }

    /**
     * Returns all inventory items currently out of stock via Salespoint {@link UniqueInventory}.
     */
    public Streamable<UniqueInventoryItem> findOutOfStockItems() {
        return uniqueInventory.findItemsOutOfStock();
    }

    /**
     * Imports additional stock for a product and persists an audit record (FR-06).
     * Creates a new {@link UniqueInventoryItem} if the product has not been stocked yet.
     */
    @Transactional
    public StockImportRecord importStock(Product product, long amount, String importedBy, String note) {
        Objects.requireNonNull(product, "product must not be null");
        requirePositiveQuantity(amount);
        if (note != null && note.length() > 500) {
            throw new IllegalArgumentException("Ghi chú không được vượt quá 500 ký tự.");
        }

        productStockLock.lockProduct(product.getId());

        Quantity delta = product.createQuantity(amount);
        Optional<UniqueInventoryItem> existing = uniqueInventory.findByProduct(product);

        long stockBefore;
        UniqueInventoryItem updatedItem;
        if (existing.isPresent()) {
            UniqueInventoryItem item = existing.get();
            stockBefore = toWholeUnits(item.getQuantity());
            try {
                Math.addExact(stockBefore, amount);
            } catch (ArithmeticException ex) {
                throw new InvalidQuantityException("Số lượng tồn kho vượt quá giới hạn cho phép.");
            }
            updatedItem = uniqueInventory.save(item.increaseQuantity(delta));
        } else {
            stockBefore = 0L;
            updatedItem = uniqueInventory.save(new UniqueInventoryItem(product, delta));
        }

        long stockAfter = toWholeUnits(updatedItem.getQuantity());
        StockImportRecord record = new StockImportRecord(
                product.getId(),
                product.getName(),
                amount,
                stockBefore,
                stockAfter,
                importedBy,
                note,
                businessTime.getTime());
        return importRecordRepository.save(record);
    }

    /**
     * Returns the ten latest stock imports without loading the full audit history.
     */
    public List<StockImportRecord> findRecentImports() {
        return importRecordRepository.findTop10ByOrderByImportedAtDescIdDesc();
    }

    /** Returns the full audit history, newest first (FR-06). */
    public List<StockImportRecord> findImportHistory() {
        return importRecordRepository.findAllByOrderByImportedAtDesc();
    }

    /**
     * Returns stock import records for a specific product ordered from newest to oldest (FR-06).
     */
    public List<StockImportRecord> findImportHistoryByProduct(ProductIdentifier productId) {
        Objects.requireNonNull(productId, "productId must not be null");
        return importRecordRepository.findByProductIdOrderByImportedAtDesc(productId.toString());
    }

    /**
     * Checks whether the store currently holds at least {@code requestedAmount} units (FR-09).
     */
    public boolean hasSufficientStock(ProductIdentifier productId, long requestedAmount) {
        Objects.requireNonNull(productId, "productId must not be null");
        requirePositiveQuantity(requestedAmount);

        Quantity requested = Quantity.of(requestedAmount);
        return uniqueInventory.findByProductIdentifier(productId)
                .map(item -> item.hasSufficientQuantity(requested))
                .orElse(false);
    }

    /**
     * Verifies stock availability for every line in a pending checkout (FR-09).
     * Does not mutate inventory; throws {@link InsufficientStockException} if any item is short.
     */
    public void verifyStockAvailability(Map<ProductIdentifier, Long> requestedQuantities) {
        Objects.requireNonNull(requestedQuantities, "requestedQuantities must not be null");

        for (Map.Entry<ProductIdentifier, Long> entry : requestedQuantities.entrySet()) {
            ProductIdentifier productId = Objects.requireNonNull(entry.getKey(), "productId must not be null");
            Long requestedAmount = entry.getValue();
            if (requestedAmount == null) {
                throw new InvalidQuantityException("Requested quantity must not be null for product " + productId);
            }
            requirePositiveQuantity(requestedAmount);

            Quantity availableQuantity = getCurrentQuantity(productId);
            Quantity requested = Quantity.of(requestedAmount);
            if (availableQuantity.isLessThan(requested)) {
                throw new InsufficientStockException(
                        productId, requestedAmount, toWholeUnits(availableQuantity));
            }
        }
    }

    /**
     * Verifies stock availability directly for a Salespoint {@link Order} in read-only mode
     * (e.g., cart preview before checkout). Aggregates quantities across multiple
     * {@link OrderLine} entries referencing the same product and never mutates stock.
     */
    public void verifyOrderStock(Order order) {
        Map<ProductIdentifier, Long> aggregated = aggregateOrderQuantities(order);
        verifyStockAvailability(aggregated);
    }

    /**
     * Acquires deterministic {@code PESSIMISTIC_WRITE} locks on all products in {@code order}
     * and then verifies stock availability within the active transaction (FR-09, FR-11).
     *
     * <p>Checkout services MUST invoke this method inside the same {@code @Transactional}
     * boundary immediately before {@code OrderManagement.completeOrder(order)} so concurrent
     * sales of the last remaining units are serialized until commit/rollback.
     * Calling without an existing transaction is rejected rather than releasing locks early.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockAndVerifyOrderStock(Order order) {
        Map<ProductIdentifier, Long> aggregated = aggregateOrderQuantities(order);
        productStockLock.lockProductsInOrder(aggregated.keySet());
        verifyStockAvailability(aggregated);
    }

    private Map<ProductIdentifier, Long> aggregateOrderQuantities(Order order) {
        Objects.requireNonNull(order, "order must not be null");

        Map<ProductIdentifier, Long> aggregated = new LinkedHashMap<>();
        for (OrderLine line : order.getOrderLines()) {
            long lineQuantity = toWholeUnits(line.getQuantity());
            requirePositiveQuantity(lineQuantity);
            aggregated.merge(line.getProductIdentifier(), lineQuantity, Long::sum);
        }
        return aggregated;
    }

    private void requirePositiveQuantity(long amount) {
        if (amount <= 0) {
            throw new InvalidQuantityException("Quantity must be a positive integer: " + amount);
        }
    }

    private long toWholeUnits(Quantity quantity) {
        return quantity.getAmount().longValueExact();
    }
}
