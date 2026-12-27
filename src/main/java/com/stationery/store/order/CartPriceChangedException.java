package com.stationery.store.order;

/**
 * Thrown during checkout when a catalog product's price changed after it was added to the cart,
 * prompting the cashier to review the refreshed total before confirming (Business Rule 3).
 */
public class CartPriceChangedException extends RuntimeException {

    public CartPriceChangedException() {
        super("Giá sản phẩm đã thay đổi. Vui lòng kiểm tra tổng tiền mới và xác nhận bán hàng lại.");
    }
}