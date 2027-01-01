package com.stationery.store.order;

/**
 * Thrown when simulated payment processing fails or an unsupported payment method is selected.
 */
public class PaymentFailedException extends RuntimeException {

    public PaymentFailedException(String message) {
        super(message);
    }
}