package com.dispatchx.outbox.controller;

import com.dispatchx.common.dto.ApiResponse;
import com.dispatchx.common.dto.PagedResponse;
import com.dispatchx.outbox.dto.OutboxEventResponse;
import com.dispatchx.outbox.entity.OutboxStatus;
import com.dispatchx.outbox.service.OutboxService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/outbox")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Outbox", description = "Transactional outbox monitoring and manual relay/retry")
public class AdminOutboxController {

    private final OutboxService outboxService;

    public AdminOutboxController(OutboxService outboxService) {
        this.outboxService = outboxService;
    }

    @GetMapping
    @Operation(summary = "View transactional outbox events with optional status filter")
    public ResponseEntity<ApiResponse<PagedResponse<OutboxEventResponse>>> listOutboxEvents(
            @RequestParam(required = false) OutboxStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(ApiResponse.ok(outboxService.getOutboxEvents(status, page, size)));
    }

    @PostMapping("/relay")
    @Operation(summary = "Manually trigger outbox relay for pending/due events")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> triggerRelay() {
        int published = outboxService.relayPendingEvents();
        return ResponseEntity.ok(ApiResponse.ok("Outbox relay completed", Map.of("publishedCount", published)));
    }

    @PostMapping("/{outboxId}/retry")
    @Operation(summary = "Retry publishing a failed or dead-letter outbox event")
    public ResponseEntity<ApiResponse<OutboxEventResponse>> retryEvent(@PathVariable Long outboxId) {
        return ResponseEntity.ok(ApiResponse.ok("Retry attempted", outboxService.retryEvent(outboxId)));
    }
}
