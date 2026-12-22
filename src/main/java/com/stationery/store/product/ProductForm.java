package com.stationery.store.product;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public class ProductForm {

    @NotBlank @Size(max = 150)
    private String name;

    @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 12, fraction = 0)
    private BigDecimal price;

    @NotBlank @Size(max = 80)
    private String category;

    @NotBlank @Size(max = 80)
    private String brand;

    @NotBlank @Size(max = 40)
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
