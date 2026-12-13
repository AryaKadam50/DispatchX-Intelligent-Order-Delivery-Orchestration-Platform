package com.dispatchx.order.controller;

import com.dispatchx.auth.security.UserPrincipal;
import com.dispatchx.common.dto.ApiResponse;
import com.dispatchx.common.dto.PagedResponse;
import com.dispatchx.idempotency.service.IdempotencyService.IdempotentExecutionResult;
import com.dispatchx.order.dto.CheckoutRequest;
import com.dispatchx.order.dto.OrderResponse;
import com.dispatchx.order.dto.OrderStatusResponse;
import com.dispatchx.order.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/orders")
@PreAuthorize("hasRole('CUSTOMER')")
@Tag(name = "Customer Orders", description = "Customer checkout, order tracking, history, and cancellation")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping("/checkout")
    @Operation(summary = "Checkout customer cart with optional Idempotency-Key header")
    public ResponseEntity<ApiResponse<OrderResponse>> checkout(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CheckoutRequest request
    ) {
        IdempotentExecutionResult<OrderResponse> execution =
                orderService.checkout(principal.getId(), request, idempotencyKey);
        OrderResponse order = execution.result();

        if (execution.replayed()) {
            return ResponseEntity.ok(ApiResponse.ok("Idempotent replay: returning original checkout result", order));
        }

        String msg = order.status().name().equals("PAYMENT_CONFIRMED")
                ? "Order placed and payment confirmed"
                : "Order created but payment failed; inventory restored";
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(msg, order));
    }

    @GetMapping
    @Operation(summary = "List authenticated customer's order history")
    public ResponseEntity<ApiResponse<PagedResponse<OrderResponse>>> listMyOrders(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(ApiResponse.ok(orderService.getCustomerOrders(principal.getId(), page, size)));
    }

    @GetMapping("/{orderId}")
    @Operation(summary = "View individual order details (customer ownership enforced)")
    public ResponseEntity<ApiResponse<OrderResponse>> getMyOrder(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long orderId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(orderService.getCustomerOrder(principal.getId(), orderId)));
    }

    @GetMapping("/{orderId}/status")
    @Operation(summary = "View order status and allowed next lifecycle transitions")
    public ResponseEntity<ApiResponse<OrderStatusResponse>> getMyOrderStatus(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long orderId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(orderService.getCustomerOrderStatus(principal.getId(), orderId)));
    }

    @PostMapping("/{orderId}/cancel")
    @Operation(summary = "Cancel a customer order if it is in a cancellable state")
    public ResponseEntity<ApiResponse<OrderResponse>> cancelMyOrder(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long orderId,
            @RequestParam(required = false) String reason
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Order cancelled", orderService.cancelCustomerOrder(principal.getId(), orderId, reason)));
    }
}
