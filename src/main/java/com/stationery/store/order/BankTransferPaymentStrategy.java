package com.stationery.store.order;

import javax.money.MonetaryAmount;
import org.salespointframework.payment.PaymentMethod;
import org.springframework.stereotype.Component;

/**
 * Simulated bank transfer payment using {@link BankTransferPayment}.
 */
@Component
public class BankTransferPaymentStrategy implements SimulatedPaymentStrategy {

    public static final String CODE = "BANK_TRANSFER";

    @Override
    public String getCode() {
        return CODE;
    }

    @Override
    public String getDisplayName() {
        return "Chuyển khoản ngân hàng (mô phỏng)";
    }

    @Override
    public PaymentMethod createPaymentMethod() {
        return BankTransferPayment.INSTANCE;
    }

    @Override
    public boolean processPayment(MonetaryAmount amount) {
        return amount != null && amount.isPositive();
    }
}