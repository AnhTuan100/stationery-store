package com.stationery.store.order;

/**
 * Thrown when checkout is attempted with an empty shopping cart.
 */
public class EmptyCartException extends RuntimeException {

    public EmptyCartException() {
        super("Giỏ hàng đang trống. Vui lòng thêm sản phẩm trước khi thanh toán.");
    }
}