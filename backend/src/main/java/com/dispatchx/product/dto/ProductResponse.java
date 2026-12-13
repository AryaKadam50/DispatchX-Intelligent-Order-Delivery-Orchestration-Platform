package com.dispatchx.product.dto;

import com.dispatchx.inventory.entity.Inventory;
import com.dispatchx.product.entity.Product;

import java.math.BigDecimal;

public record ProductResponse(
        Long id,
        Long storeId,
        String storeName,
        String storeZone,
        String sku,
        String name,
        String description,
        String category,
        BigDecimal price,
        boolean active,
        Integer availableQuantity,
        Integer reservedQuantity,
        Integer lowStockThreshold,
        boolean inStock
) {
    public ProductResponse(
            Long id,
            Long storeId,
            String storeName,
            String storeZone,
            String sku,
            String name,
            String description,
            String category,
            BigDecimal price,
            boolean active,
            Integer availableQuantity,
            Integer reservedQuantity,
            Integer lowStockThreshold
    ) {
        this(
                id,
                storeId,
                storeName,
                storeZone,
                sku,
                name,
                description,
                category,
                price,
                active,
                availableQuantity,
                reservedQuantity,
                lowStockThreshold,
                active && availableQuantity != null && availableQuantity > 0
        );
    }

    public static ProductResponse from(Product product, Inventory inventory) {
        return new ProductResponse(
                product.getId(),
                product.getStore().getId(),
                product.getStore().getName(),
                product.getStore().getZone(),
                product.getSku(),
                product.getName(),
                product.getDescription(),
                product.getCategory(),
                product.getPrice(),
                product.isActive(),
                inventory.getAvailableQuantity(),
                inventory.getReservedQuantity(),
                inventory.getLowStockThreshold()
        );
    }
}
