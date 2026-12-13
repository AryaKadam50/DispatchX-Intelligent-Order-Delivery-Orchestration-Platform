package com.dispatchx.inventory.controller;

import com.dispatchx.common.dto.ApiResponse;
import com.dispatchx.common.dto.PagedResponse;
import com.dispatchx.inventory.dto.InventoryResponse;
import com.dispatchx.inventory.dto.InventoryUpdateRequest;
import com.dispatchx.inventory.service.InventoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/inventory")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Inventory", description = "Admin inventory monitoring and stock updates")
public class AdminInventoryController {

    private final InventoryService inventoryService;

    public AdminInventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @GetMapping
    @Operation(summary = "View inventory across stores with optional low-stock filter")
    public ResponseEntity<ApiResponse<PagedResponse<InventoryResponse>>> listInventory(
            @RequestParam(required = false) Long storeId,
            @RequestParam(defaultValue = "false") boolean lowStockOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                inventoryService.getInventoryForAdmin(storeId, lowStockOnly, page, size)));
    }

    @PutMapping("/{productId}")
    @Operation(summary = "Update available stock and low-stock threshold for a product")
    public ResponseEntity<ApiResponse<InventoryResponse>> updateInventory(
            @PathVariable Long productId,
            @Valid @RequestBody InventoryUpdateRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Inventory updated", inventoryService.updateInventory(productId, request)));
    }
}
