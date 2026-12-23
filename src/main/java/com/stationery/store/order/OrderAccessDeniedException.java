package com.stationery.store.order;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Thrown when a staff member tries to inspect an order belonging to another user (FR-12, NFR-03).
 */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class OrderAccessDeniedException extends RuntimeException {

    public OrderAccessDeniedException() {
        super("Bạn không có quyền truy cập đơn hàng này.");
    }
}