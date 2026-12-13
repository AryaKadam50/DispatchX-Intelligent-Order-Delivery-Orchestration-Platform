package com.dispatchx.cart.dto;

import java.math.BigDecimal;
import java.util.List;

public record CartResponse(
        Long cartId,
        Long storeId,
        String storeName,
        String storeZone,
        List<CartItemResponse> items,
        int totalItems,
        BigDecimal subtotalAmount,
        BigDecimal deliveryFee,
        BigDecimal totalAmount,
        boolean checkoutReady,
        List<String> validationIssues
) {
}
