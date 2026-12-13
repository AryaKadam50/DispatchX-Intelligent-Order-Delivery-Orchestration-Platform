package com.dispatchx.auth;

import com.dispatchx.auth.dto.LoginRequest;
import com.dispatchx.auth.dto.RegisterRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthAndSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void registersNewCustomerAndRejectsDuplicateEmail() throws Exception {
        RegisterRequest req = new RegisterRequest(
                "new.customer@dispatchx.io",
                "StrongPass@123",
                "Meera Joshi",
                "+919811112222",
                "12 Linking Road, Bandra",
                "Bandra",
                19.0625,
                72.8350
        );

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.user.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.data.user.customerId").isNumber());

        // Duplicate email must return 409 Conflict
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void seededUsersAuthenticateAndEnforceRoleBasedAuthorization() throws Exception {
        String adminToken = loginAndGetToken("admin@dispatchx.io", "DispatchX@123");
        String customerToken = loginAndGetToken("customer@dispatchx.io", "DispatchX@123");
        String riderToken = loginAndGetToken("rider1@dispatchx.io", "DispatchX@123");

        // Admin access
        mockMvc.perform(get("/api/v1/admin/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activeStores").value(3))
                .andExpect(jsonPath("$.data.totalProducts").value(7));

        mockMvc.perform(get("/api/v1/delivery/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isForbidden());

        // Customer access
        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.data.customerId").value(1));

        mockMvc.perform(get("/api/v1/admin/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        // Delivery partner access
        mockMvc.perform(get("/api/v1/delivery/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + riderToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.zone").value("Bandra"))
                .andExpect(jsonPath("$.data.availabilityStatus").value("AVAILABLE"));

        mockMvc.perform(get("/api/v1/admin/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + riderToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void rejectsInvalidCredentialsAndUnauthenticatedAccess() throws Exception {
        LoginRequest badLogin = new LoginRequest("admin@dispatchx.io", "WrongPassword");
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(badLogin)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void listsSeededActiveStoresPublicly() throws Exception {
        mockMvc.perform(get("/api/v1/stores"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(3))
                .andExpect(jsonPath("$.data.totalElements").value(3));

        mockMvc.perform(get("/api/v1/stores").param("zone", "Bandra"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].zone").value("Bandra"));
    }

    private String loginAndGetToken(String email, String password) throws Exception {
        LoginRequest request = new LoginRequest(email, password);
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        String token = root.path("data").path("accessToken").asText();
        assertThat(token).isNotBlank();
        return token;
    }
}
