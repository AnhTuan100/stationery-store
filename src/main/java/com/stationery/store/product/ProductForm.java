package com.stationery.store.product;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public class ProductForm {

    @NotBlank(message = "Vui lòng nhập tên sản phẩm.")
    @Size(max = 150, message = "Tên sản phẩm không được vượt quá 150 ký tự.")
    private String name;

    @NotNull(message = "Vui lòng nhập giá bán.")
    @DecimalMin(value = "0", inclusive = false, message = "Giá bán phải lớn hơn 0.")
    @Digits(integer = 12, fraction = 0, message = "Giá bán phải là số nguyên, tối đa 12 chữ số.")
    private BigDecimal price;

    @NotBlank(message = "Vui lòng nhập danh mục.")
    @Size(max = 80, message = "Danh mục không được vượt quá 80 ký tự.")
    private String category;

    @NotBlank(message = "Vui lòng nhập thương hiệu.")
    @Size(max = 80, message = "Thương hiệu không được vượt quá 80 ký tự.")
    private String brand;

    @NotBlank(message = "Vui lòng nhập đơn vị tính.")
    @Size(max = 40, message = "Đơn vị tính không được vượt quá 40 ký tự.")
    private String unit;

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getBrand() { return brand; }
    public void setBrand(String brand) { this.brand = brand; }
    public String getUnit() { return unit; }
    public void setUnit(String unit) { this.unit = unit; }
}
