package com.stationery.store.order;

import javax.money.MonetaryAmount;
import org.salespointframework.payment.Cash;
import org.salespointframework.payment.PaymentMethod;
import org.springframework.stereotype.Component;

/**
 * Simulated cash payment backed by Salespoint's built-in {@link Cash#CASH}.
 */
@Component
public class CashPaymentStrategy implements SimulatedPaymentStrategy {

    public static final String CODE = "CASH";

    @Override
    public String getCode() {
        return CODE;
    }

    @Override
    public String getDisplayName() {
        return "Tiền mặt";
    }

    @Override
    public PaymentMethod createPaymentMethod() {
        return Cash.CASH;
    }

    @Override
    public boolean processPayment(MonetaryAmount amount) {
        return amount != null && amount.isPositive();
    }
}