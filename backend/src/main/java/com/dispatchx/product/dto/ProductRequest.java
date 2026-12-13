package com.dispatchx.product.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record ProductRequest(
        @NotNull(message = "Store ID is required")
        Long storeId,

        @NotBlank(message = "SKU is required")
        @Size(max = 64, message = "SKU cannot exceed 64 characters")
        String sku,

        @NotBlank(message = "Product name is required")
        @Size(max = 160, message = "Product name cannot exceed 160 characters")
        String name,

        @Size(max = 500, message = "Description cannot exceed 500 characters")
        String description,

        @NotBlank(message = "Category is required")
        @Size(max = 80, message = "Category cannot exceed 80 characters")
        String category,

        @NotNull(message = "Price is required")
        @DecimalMin(value = "0.01", message = "Price must be greater than 0")
        @Digits(integer = 10, fraction = 2, message = "Price must have at most 2 decimal places")
        BigDecimal price,

        @Min(value = 0, message = "Initial stock cannot be negative")
        Integer initialStock,

        @Min(value = 0, message = "Low stock threshold cannot be negative")
        Integer lowStockThreshold
) {
}
