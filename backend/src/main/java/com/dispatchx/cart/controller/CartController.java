package com.dispatchx.cart.controller;

import com.dispatchx.auth.security.UserPrincipal;
import com.dispatchx.cart.dto.AddToCartRequest;
import com.dispatchx.cart.dto.CartResponse;
import com.dispatchx.cart.dto.UpdateCartItemRequest;
import com.dispatchx.cart.service.CartService;
import com.dispatchx.common.dto.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/cart")
@PreAuthorize("hasRole('CUSTOMER')")
@Tag(name = "Shopping Cart", description = "Customer shopping cart endpoints")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    @Operation(summary = "View current customer cart with server-calculated totals")
    public ResponseEntity<ApiResponse<CartResponse>> getCart(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.ok(cartService.getCart(principal.getId())));
    }

    @PostMapping("/items")
    @Operation(summary = "Add a product to cart")
    public ResponseEntity<ApiResponse<CartResponse>> addItem(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody AddToCartRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Item added to cart", cartService.addItem(principal.getId(), request)));
    }

    @PutMapping("/items/{productId}")
    @Operation(summary = "Update item quantity in cart (0 removes item)")
    public ResponseEntity<ApiResponse<CartResponse>> updateItem(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long productId,
            @Valid @RequestBody UpdateCartItemRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Cart updated", cartService.updateItemQuantity(principal.getId(), productId, request)));
    }

    @DeleteMapping("/items/{productId}")
    @Operation(summary = "Remove a product from cart")
    public ResponseEntity<ApiResponse<CartResponse>> removeItem(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long productId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Item removed from cart", cartService.removeItem(principal.getId(), productId)));
    }

    @DeleteMapping
    @Operation(summary = "Clear entire cart")
    public ResponseEntity<ApiResponse<Void>> clearCart(@AuthenticationPrincipal UserPrincipal principal) {
        cartService.clearCartForUser(principal.getId());
        return ResponseEntity.ok(ApiResponse.ok("Cart cleared", null));
    }
}
