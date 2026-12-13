package com.dispatchx.auth.controller;

import com.dispatchx.auth.dto.AuthResponse;
import com.dispatchx.auth.dto.LoginRequest;
import com.dispatchx.auth.dto.RegisterRequest;
import com.dispatchx.auth.dto.UserProfileResponse;
import com.dispatchx.auth.security.UserPrincipal;
import com.dispatchx.auth.service.AuthService;
import com.dispatchx.common.dto.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Customer registration, multi-role login, and current user profile")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    @Operation(summary = "Register a new customer account")
    public ResponseEntity<ApiResponse<AuthResponse>> register(@Valid @RequestBody RegisterRequest request) {
        AuthResponse response = authService.registerCustomer(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Customer registered successfully", response));
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate as Customer, Admin, or Delivery Partner")
    public ResponseEntity<ApiResponse<AuthResponse>> login(@Valid @RequestBody LoginRequest request) {
        AuthResponse response = authService.login(request);
        return ResponseEntity.ok(ApiResponse.ok("Login successful", response));
    }

    @GetMapping("/me")
    @Operation(summary = "Get current authenticated user profile")
    public ResponseEntity<ApiResponse<UserProfileResponse>> me(@AuthenticationPrincipal UserPrincipal principal) {
        UserProfileResponse profile = authService.getCurrentProfile(principal.getId());
        return ResponseEntity.ok(ApiResponse.ok(profile));
    }
}
