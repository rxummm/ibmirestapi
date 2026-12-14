package com.example.ibmirestapi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private String token(String clientId, String secret, String scope) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "client_credentials")
                        .param("client_id", clientId)
                        .param("client_secret", secret)
                        .param("scope", scope))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
        return node.get("access_token").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    @Test
    void ordersCursorPaginationUsesKeyset() throws Exception {
        String token = token("ibmiops", "change-me-iops", "orders.read");

        mockMvc.perform(get("/api/v1/servers/US400CND/orders/cursor?size=2")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(2)))
                .andExpect(jsonPath("$.data.hasMore").value(true))
                .andExpect(jsonPath("$.data.nextCursor").value(1002));

        mockMvc.perform(get("/api/v1/servers/US400CND/orders/cursor?size=2&afterOrderId=1002")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].orderId").value(1003))
                .andExpect(jsonPath("$.data.hasMore").value(false));
    }

    @Test
    void requiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/servers"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsInvalidClient() throws Exception {
        mockMvc.perform(post("/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "client_credentials")
                        .param("client_id", "ibmiops")
                        .param("client_secret", "wrong"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void listsServersAndMetadata() throws Exception {
        String token = token("ibmiops", "change-me-iops", "ibmi.read");

        mockMvc.perform(get("/api/v1/servers").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].serverId").value("US400CND"))
                .andExpect(jsonPath("$.data[1].serverId").value("US400HKD"));

        mockMvc.perform(get("/api/v1/servers/US400CND/ibmi/system").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.serverId").value("US400CND"));

        mockMvc.perform(get("/api/v1/servers/US400CND/ibmi/libraries").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasItem("ORDERLIB")));

        mockMvc.perform(get("/api/v1/servers/US400CND/ibmi/ORDERLIB/tables").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasItem("ORDERS")))
                .andExpect(jsonPath("$.data", org.hamcrest.Matchers.not(hasItem("CALENDAR"))));
    }

    @Test
    void genericQueryUsesWhitelist() throws Exception {
        String token = token("ibmiops", "change-me-iops", "ibmi.read");

        mockMvc.perform(get("/api/v1/servers/US400CND/ORDERLIB/ORDERS?page=0&size=2")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.columns", hasItem("ORDER_ID")))
                .andExpect(jsonPath("$.data.rows", hasSize(2)))
                .andExpect(jsonPath("$.data.totalElements").value(4));

        mockMvc.perform(get("/api/v1/servers/US400CND/ORDERLIB/CUSTOMERS")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TABLE_NOT_ALLOWED"));
    }

    @Test
    void modulesAreServerSpecific() throws Exception {
        String token = token("ibmiops", "change-me-iops", "orders.read customers.read");

        mockMvc.perform(get("/api/v1/servers/US400CND/orders").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(4)));

        mockMvc.perform(get("/api/v1/servers/US400CND/orders?status=OPEN").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(2)))
                .andExpect(jsonPath("$.data.content[0].status").value("OPEN"));

        mockMvc.perform(get("/api/v1/servers/US400CND/orders?minAmount=100").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2));

        mockMvc.perform(get("/api/v1/servers/US400HKD/customers").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(3)));

        mockMvc.perform(get("/api/v1/servers/US400HKD/orders").header("Authorization", bearer(token)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MODULE_NOT_ENABLED_ON_SERVER"));

        mockMvc.perform(get("/api/v1/servers/US400CND/customers").header("Authorization", bearer(token)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MODULE_NOT_ENABLED_ON_SERVER"));
    }

    @Test
    void scopesAndServerAclAreEnforced() throws Exception {
        String readOnly = token("ai-agent", "change-me-ai", "ibmi.read");
        mockMvc.perform(get("/api/v1/servers/US400CND/orders").header("Authorization", bearer(readOnly)))
                .andExpect(status().isForbidden());

        String cndOnly = token("cnd-only", "change-me-cnd", "ibmi.read");
        mockMvc.perform(get("/api/v1/servers/US400CND/ibmi/libraries").header("Authorization", bearer(cndOnly)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/servers/US400HKD/ibmi/libraries").header("Authorization", bearer(cndOnly)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SERVER_FORBIDDEN"));
    }
}
