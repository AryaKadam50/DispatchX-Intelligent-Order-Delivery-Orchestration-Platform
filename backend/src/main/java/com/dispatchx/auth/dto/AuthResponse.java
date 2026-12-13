package com.dispatchx.auth.dto;

public record AuthResponse(
        String accessToken,
        String tokenType,
        UserProfileResponse user
) {
    public static AuthResponse bearer(String token, UserProfileResponse user) {
        return new AuthResponse(token, "Bearer", user);
    }
}
