package com.stationery.store.order;

import java.util.Objects;
import javax.money.MonetaryAmount;
import org.salespointframework.catalog.Product.ProductIdentifier;
import org.salespointframework.order.OrderLine;

/**
 * Read-only view of a Salespoint {@link OrderLine}, exposing both line total
 * and unit price captured at the time of sale (FR-10, Business Rule 8).
 */
public record OrderLineView(
        ProductIdentifier productId,
        String productName,
        long quantity,
        MonetaryAmount unitPrice,
        MonetaryAmount lineTotal) {

    public static OrderLineView from(OrderLine line) {
        Objects.requireNonNull(line, "line must not be null");
        long quantity = line.getQuantity().getAmount().longValueExact();
        MonetaryAmount lineTotal = line.getPrice();
        MonetaryAmount unitPrice = lineTotal.divide(quantity);
        return new OrderLineView(
                line.getProductIdentifier(),
                line.getProductName(),
                quantity,
                unitPrice,
                lineTotal);
    }
}