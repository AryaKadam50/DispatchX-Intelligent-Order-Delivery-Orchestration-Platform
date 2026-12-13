package com.dispatchx.product.controller;

import com.dispatchx.common.dto.ApiResponse;
import com.dispatchx.common.dto.PagedResponse;
import com.dispatchx.product.dto.ProductResponse;
import com.dispatchx.product.service.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/products")
@Tag(name = "Products", description = "Public product catalog browsing and search")
public class ProductController {

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping
    @Operation(summary = "Browse and search active products with live stock")
    public ResponseEntity<ApiResponse<PagedResponse<ProductResponse>>> listProducts(
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                productService.searchActiveProducts(storeId, category, q, page, size)));
    }

    @GetMapping("/{productId}")
    @Operation(summary = "Get active product details and availability")
    public ResponseEntity<ApiResponse<ProductResponse>> getProduct(@PathVariable Long productId) {
        return ResponseEntity.ok(ApiResponse.ok(productService.getActiveProduct(productId)));
    }
}
