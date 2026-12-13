package com.dispatchx.store.controller;

import com.dispatchx.common.dto.ApiResponse;
import com.dispatchx.common.dto.PagedResponse;
import com.dispatchx.store.dto.StoreRequest;
import com.dispatchx.store.dto.StoreSummaryResponse;
import com.dispatchx.store.service.StoreService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/stores")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Stores", description = "Admin store management endpoints")
public class AdminStoreController {

    private final StoreService storeService;

    public AdminStoreController(StoreService storeService) {
        this.storeService = storeService;
    }

    @GetMapping
    @Operation(summary = "List all stores (including inactive)")
    public ResponseEntity<ApiResponse<PagedResponse<StoreSummaryResponse>>> listAllStores(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(ApiResponse.ok(storeService.getAllStoresForAdmin(page, size)));
    }

    @PostMapping
    @Operation(summary = "Create a new dark store")
    public ResponseEntity<ApiResponse<StoreSummaryResponse>> createStore(@Valid @RequestBody StoreRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Store created", storeService.createStore(request)));
    }

    @PutMapping("/{storeId}")
    @Operation(summary = "Update an existing store")
    public ResponseEntity<ApiResponse<StoreSummaryResponse>> updateStore(
            @PathVariable Long storeId,
            @Valid @RequestBody StoreRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Store updated", storeService.updateStore(storeId, request)));
    }

    @PatchMapping("/{storeId}/deactivate")
    @Operation(summary = "Deactivate a store")
    public ResponseEntity<ApiResponse<StoreSummaryResponse>> deactivateStore(@PathVariable Long storeId) {
        return ResponseEntity.ok(ApiResponse.ok("Store deactivated", storeService.setStoreActiveStatus(storeId, false)));
    }

    @PatchMapping("/{storeId}/activate")
    @Operation(summary = "Activate a store")
    public ResponseEntity<ApiResponse<StoreSummaryResponse>> activateStore(@PathVariable Long storeId) {
        return ResponseEntity.ok(ApiResponse.ok("Store activated", storeService.setStoreActiveStatus(storeId, true)));
    }
}
