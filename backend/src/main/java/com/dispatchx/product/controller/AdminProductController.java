package com.dispatchx.product.controller;

import com.dispatchx.common.dto.ApiResponse;
import com.dispatchx.common.dto.PagedResponse;
import com.dispatchx.product.dto.ProductRequest;
import com.dispatchx.product.dto.ProductResponse;
import com.dispatchx.product.service.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/products")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Products", description = "Admin product catalog management")
public class AdminProductController {

    private final ProductService productService;

    public AdminProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping
    @Operation(summary = "List all products across stores (including inactive)")
    public ResponseEntity<ApiResponse<PagedResponse<ProductResponse>>> listAllProducts(
            @RequestParam(required = false) Long storeId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                productService.getAllProductsForAdmin(storeId, page, size)));
    }

    @PostMapping
    @Operation(summary = "Create a new product and initialize inventory")
    public ResponseEntity<ApiResponse<ProductResponse>> createProduct(@Valid @RequestBody ProductRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Product created", productService.createProduct(request)));
    }

    @PutMapping("/{productId}")
    @Operation(summary = "Update product metadata and price")
    public ResponseEntity<ApiResponse<ProductResponse>> updateProduct(
            @PathVariable Long productId,
            @Valid @RequestBody ProductRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Product updated", productService.updateProduct(productId, request)));
    }

    @PatchMapping("/{productId}/deactivate")
    @Operation(summary = "Deactivate a product so it cannot be purchased")
    public ResponseEntity<ApiResponse<ProductResponse>> deactivateProduct(@PathVariable Long productId) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Product deactivated", productService.setProductActiveStatus(productId, false)));
    }

    @PatchMapping("/{productId}/activate")
    @Operation(summary = "Activate a product")
    public ResponseEntity<ApiResponse<ProductResponse>> activateProduct(@PathVariable Long productId) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Product activated", productService.setProductActiveStatus(productId, true)));
    }
}
