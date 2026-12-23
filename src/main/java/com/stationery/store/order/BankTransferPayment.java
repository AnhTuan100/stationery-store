package com.stationery.store.order;

import org.salespointframework.payment.PaymentMethod;

/**
 * Serializable Salespoint {@link PaymentMethod} representing simulated bank transfer at the counter.
 */
public final class BankTransferPayment extends PaymentMethod {

    private static final long serialVersionUID = 1L;
    public static final BankTransferPayment INSTANCE = new BankTransferPayment();

    private BankTransferPayment() {
        super("Chuyển khoản ngân hàng (mô phỏng)");
    }
}