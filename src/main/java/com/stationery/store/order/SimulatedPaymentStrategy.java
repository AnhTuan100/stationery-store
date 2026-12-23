package com.stationery.store.order;

import javax.money.MonetaryAmount;
import org.salespointframework.payment.PaymentMethod;

/**
 * Strategy interface for simulated checkout payment methods (FR-09).
 */
public interface SimulatedPaymentStrategy {

    /**
     * Unique code submitted by the checkout form (e.g., CASH, BANK_TRANSFER).
     */
    String getCode();

    /**
     * Human-readable Vietnamese label displayed on the checkout UI.
     */
    String getDisplayName();

    /**
     * Creates the Salespoint {@link PaymentMethod} persisted on the {@code Order}.
     */
    PaymentMethod createPaymentMethod();

    /**
     * Simulates payment execution for the server-calculated order total.
     *
     * @return {@code true} if simulated payment succeeds, {@code false} otherwise
     */
    boolean processPayment(MonetaryAmount amount);
}