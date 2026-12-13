package com.dispatchx.cart.dto;

import java.math.BigDecimal;

public record CartItemResponse(
        Long itemId,
        Long productId,
        String sku,
        String productName,
        String category,
        BigDecimal unitPrice,
        Integer quantity,
        BigDecimal lineTotal,
        Integer availableQuantity,
        boolean active,
        boolean stockSufficient
) {
}
