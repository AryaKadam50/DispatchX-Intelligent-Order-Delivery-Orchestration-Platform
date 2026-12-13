package com.dispatchx.store.controller;

import com.dispatchx.common.dto.ApiResponse;
import com.dispatchx.store.dto.StoreSummaryResponse;
import com.dispatchx.store.repository.StoreRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/stores")
@Tag(name = "Stores", description = "Public store discovery endpoints")
public class StoreController {

    private final StoreRepository storeRepository;

    public StoreController(StoreRepository storeRepository) {
        this.storeRepository = storeRepository;
    }

    @GetMapping
    @Operation(summary = "List active dark stores, optionally filtered by zone")
    public ResponseEntity<ApiResponse<List<StoreSummaryResponse>>> listActiveStores(
            @RequestParam(required = false) String zone
    ) {
        List<StoreSummaryResponse> stores = (zone == null || zone.isBlank()
                ? storeRepository.findByActiveTrue()
                : storeRepository.findByZoneIgnoreCaseAndActiveTrue(zone.trim()))
                .stream()
                .map(StoreSummaryResponse::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(stores));
    }
}
