package com.stationery.store.order;

public class CartPriceChangedException extends RuntimeException {

    public CartPriceChangedException() {
        super("Giá sản phẩm đã thay đổi. Vui lòng kiểm tra tổng tiền mới và xác nhận bán hàng lại.");
    }
}
