package com.dispatchx.payment.controller;

import com.dispatchx.common.dto.ApiResponse;
import com.dispatchx.common.dto.PagedResponse;
import com.dispatchx.common.exception.ResourceNotFoundException;
import com.dispatchx.payment.dto.PaymentResponse;
import com.dispatchx.payment.entity.Payment;
import com.dispatchx.payment.entity.PaymentStatus;
import com.dispatchx.payment.repository.PaymentRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/payments")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Payments", description = "Admin payment record retrieval")
public class AdminPaymentController {

    private final PaymentRepository paymentRepository;

    public AdminPaymentController(PaymentRepository paymentRepository) {
        this.paymentRepository = paymentRepository;
    }

    @GetMapping
    @Transactional(readOnly = true)
    @Operation(summary = "List simulated payment records with optional status filter")
    public ResponseEntity<ApiResponse<PagedResponse<PaymentResponse>>> listPayments(
            @RequestParam(required = false) PaymentStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Pageable pageable = PageRequest.of(page, Math.min(size, 50));
        Page<Payment> payments = status == null
                ? paymentRepository.findAllByOrderByCreatedAtDesc(pageable)
                : paymentRepository.findByStatusOrderByCreatedAtDesc(status, pageable);
        return ResponseEntity.ok(ApiResponse.ok(PagedResponse.from(payments.map(PaymentResponse::from))));
    }

    @GetMapping("/order/{orderId}")
    @Transactional(readOnly = true)
    @Operation(summary = "Retrieve payment record for a specific order")
    public ResponseEntity<ApiResponse<PaymentResponse>> getPaymentByOrder(@PathVariable Long orderId) {
        Payment payment = paymentRepository.findByOrderId(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found for order id: " + orderId));
        return ResponseEntity.ok(ApiResponse.ok(PaymentResponse.from(payment)));
    }
}
