package com.dispatchx.order.dto;

import com.dispatchx.order.entity.OrderStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateOrderStatusRequest(
        @NotNull(message = "Target status is required")
        OrderStatus targetStatus,

        @Size(max = 300, message = "Reason cannot exceed 300 characters")
        String reason
) {
}
