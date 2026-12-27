package com.stationery.store.inventory;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * Form backing object for recording a stock import operation (FR-06).
 */
public class StockImportForm {

    @NotBlank(message = "Vui lòng chọn sản phẩm cần nhập kho.")
    private String productId;

    private String requestToken;

    @NotNull(message = "Vui lòng nhập số lượng.")
    @Positive(message = "Số lượng nhập phải là số nguyên dương.")
    private Long quantity;

    @Size(max = 500, message = "Ghi chú không được vượt quá 500 ký tự.")
    private String note;

    public String getRequestToken() { return requestToken; }

    public void setRequestToken(String requestToken) { this.requestToken = requestToken; }

    public String getProductId() {
        return productId;
    }

    public void setProductId(String productId) {
        this.productId = productId;
    }

    public Long getQuantity() {
        return quantity;
    }

    public void setQuantity(Long quantity) {
        this.quantity = quantity;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }
}
