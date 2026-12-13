package com.dispatchx.store.controller;

import com.dispatchx.common.dto.ApiResponse;
import com.dispatchx.common.dto.PagedResponse;
import com.dispatchx.product.dto.ProductResponse;
import com.dispatchx.product.service.ProductService;
import com.dispatchx.store.dto.StoreSummaryResponse;
import com.dispatchx.store.service.StoreService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/stores")
@Tag(name = "Stores", description = "Public store discovery and store catalog endpoints")
public class StoreController {

    private final StoreService storeService;
    private final ProductService productService;

    public StoreController(StoreService storeService, ProductService productService) {
        this.storeService = storeService;
        this.productService = productService;
    }

    @GetMapping
    @Operation(summary = "List active dark stores with optional zone filter and pagination")
    public ResponseEntity<ApiResponse<PagedResponse<StoreSummaryResponse>>> listActiveStores(
            @RequestParam(required = false) String zone,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(ApiResponse.ok(storeService.getActiveStores(zone, page, size)));
    }

    @GetMapping("/{storeId}")
    @Operation(summary = "Get active store details")
    public ResponseEntity<ApiResponse<StoreSummaryResponse>> getStore(@PathVariable Long storeId) {
        return ResponseEntity.ok(ApiResponse.ok(storeService.getActiveStore(storeId)));
    }

    @GetMapping("/{storeId}/products")
    @Operation(summary = "List active products available at a selected store")
    public ResponseEntity<ApiResponse<PagedResponse<ProductResponse>>> listStoreProducts(
            @PathVariable Long storeId,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        storeService.getActiveStore(storeId);
        return ResponseEntity.ok(ApiResponse.ok(
                productService.searchActiveProducts(storeId, category, q, page, size)));
    }
}
