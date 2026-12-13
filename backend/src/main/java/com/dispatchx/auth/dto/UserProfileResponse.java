package com.dispatchx.auth.dto;

import com.dispatchx.user.entity.Role;

public record UserProfileResponse(
        Long userId,
        String email,
        String fullName,
        String phone,
        Role role,
        Long customerId,
        Long deliveryPartnerId,
        String zone
) {
}
