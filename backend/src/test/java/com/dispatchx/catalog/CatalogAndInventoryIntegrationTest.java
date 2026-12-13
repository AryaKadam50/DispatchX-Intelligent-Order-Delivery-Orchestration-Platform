package com.dispatchx.catalog;

import com.dispatchx.auth.dto.LoginRequest;
import com.dispatchx.inventory.dto.InventoryUpdateRequest;
import com.dispatchx.product.dto.ProductRequest;
import com.dispatchx.store.dto.StoreRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class CatalogAndInventoryIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void adminCrudStoreProductInventoryAndValidation() throws Exception {
        String adminToken = login("admin@dispatchx.io", "DispatchX@123");

        // 1. Create store
        StoreRequest storeReq = new StoreRequest(
                "DispatchX Dark Store - Juhu",
                "Juhu",
                "10 Juhu Tara Road, Mumbai",
                19.0988,
                72.8264,
                11
        );
        MvcResult storeRes = mockMvc.perform(post("/api/v1/admin/stores")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(storeReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.zone").value("Juhu"))
                .andReturn();
        long storeId = objectMapper.readTree(storeRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // 2. Validation check on invalid product price
        ProductRequest badProduct = new ProductRequest(
                storeId, "DX-JUH-000", "Invalid Price Item", "Desc", "Snacks", new BigDecimal("-5.00"), 10, 2);
        mockMvc.perform(post("/api/v1/admin/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(badProduct)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.price").exists());

        // 3. Create valid product + inventory
        ProductRequest goodProduct = new ProductRequest(
                storeId, "DX-JUH-001", "Artisanal Gelato Tub", "Belgian chocolate 500ml",
                "Desserts", new BigDecimal("320.00"), 14, 4);
        MvcResult prodRes = mockMvc.perform(post("/api/v1/admin/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(goodProduct)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.availableQuantity").value(14))
                .andReturn();
        long productId = objectMapper.readTree(prodRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // 4. Duplicate SKU rejected with 409
        mockMvc.perform(post("/api/v1/admin/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(goodProduct)))
                .andExpect(status().isConflict());

        // 5. Public search finds product at store
        mockMvc.perform(get("/api/v1/stores/" + storeId + "/products").param("q", "Gelato"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].sku").value("DX-JUH-001"));

        // 6. Admin updates inventory
        InventoryUpdateRequest invReq = new InventoryUpdateRequest(3, 5);
        mockMvc.perform(put("/api/v1/admin/inventory/" + productId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.availableQuantity").value(3))
                .andExpect(jsonPath("$.data.lowStock").value(true));

        // 7. Deactivate product -> hidden from public catalog
        mockMvc.perform(patch("/api/v1/admin/products/" + productId + "/deactivate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.active").value(false));

        mockMvc.perform(get("/api/v1/products/" + productId))
                .andExpect(status().isNotFound());

        // 8. Deactivate store -> hidden from public stores
        mockMvc.perform(patch("/api/v1/admin/stores/" + storeId + "/deactivate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.active").value(false));

        mockMvc.perform(get("/api/v1/stores/" + storeId))
                .andExpect(status().isNotFound());
    }

    private String login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(email, password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.path("data").path("accessToken").asText();
    }
}
