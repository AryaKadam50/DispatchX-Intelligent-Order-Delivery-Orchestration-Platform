package com.dispatchx.inventory.dto;

import java.time.Instant;

public record InventoryResponse(
        Long inventoryId,
        Long productId,
        String sku,
        String productName,
        Long storeId,
        String storeName,
        Integer availableQuantity,
        Integer reservedQuantity,
        Integer lowStockThreshold,
        boolean lowStock,
        Long version,
        Instant updatedAt
) {
    public InventoryResponse(
            Long inventoryId,
            Long productId,
            String sku,
            String productName,
            Long storeId,
            String storeName,
            Integer availableQuantity,
            Integer reservedQuantity,
            Integer lowStockThreshold,
            Long version,
            Instant updatedAt
    ) {
        this(
                inventoryId,
                productId,
                sku,
                productName,
                storeId,
                storeName,
                availableQuantity,
                reservedQuantity,
                lowStockThreshold,
                availableQuantity <= lowStockThreshold,
                version,
                updatedAt
        );
    }
}
