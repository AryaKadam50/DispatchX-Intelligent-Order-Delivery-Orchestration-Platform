package com.dispatchx.auth.security;

import com.dispatchx.user.entity.Role;
import com.dispatchx.user.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String TEST_SECRET = "dispatchx-unit-test-secret-key-with-at-least-32-bytes";

    @Test
    void generatesAndValidatesTokenClaims() {
        JwtService jwtService = new JwtService(TEST_SECRET, 3600000L);
        User user = new User("test@dispatchx.io", "hash", "Test User", "+919800000000", Role.CUSTOMER);
        ReflectionTestUtils.setField(user, "id", 42L);
        UserPrincipal principal = new UserPrincipal(user);

        String token = jwtService.generateToken(principal);

        assertThat(jwtService.extractEmail(token)).isEqualTo("test@dispatchx.io");
        assertThat(jwtService.extractRole(token)).isEqualTo(Role.CUSTOMER);
        assertThat(jwtService.isTokenValid(token, "test@dispatchx.io")).isTrue();
        assertThat(jwtService.isTokenValid(token, "other@dispatchx.io")).isFalse();
    }

    @Test
    void rejectsShortJwtSecret() {
        assertThatThrownBy(() -> new JwtService("too-short", 3600000L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("32 bytes");
    }
}
