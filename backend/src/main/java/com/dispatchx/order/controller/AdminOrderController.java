package com.dispatchx.order.controller;

import com.dispatchx.common.dto.ApiResponse;
import com.dispatchx.common.dto.PagedResponse;
import com.dispatchx.order.dto.OrderResponse;
import com.dispatchx.order.dto.UpdateOrderStatusRequest;
import com.dispatchx.order.entity.OrderStatus;
import com.dispatchx.order.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/orders")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Orders", description = "Admin order monitoring and lifecycle transitions")
public class AdminOrderController {

    private final OrderService orderService;

    public AdminOrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    @Operation(summary = "List all orders with optional status filter")
    public ResponseEntity<ApiResponse<PagedResponse<OrderResponse>>> listOrders(
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(ApiResponse.ok(orderService.getAllOrdersForAdmin(status, page, size)));
    }

    @GetMapping("/{orderId}")
    @Operation(summary = "View full details for any order")
    public ResponseEntity<ApiResponse<OrderResponse>> getOrder(@PathVariable Long orderId) {
        return ResponseEntity.ok(ApiResponse.ok(orderService.getOrderForAdmin(orderId)));
    }

    @PatchMapping("/{orderId}/status")
    @Operation(summary = "Transition order to a valid next status")
    public ResponseEntity<ApiResponse<OrderResponse>> updateStatus(
            @PathVariable Long orderId,
            @Valid @RequestBody UpdateOrderStatusRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Order status updated", orderService.updateOrderStatusAsAdmin(orderId, request)));
    }
}
