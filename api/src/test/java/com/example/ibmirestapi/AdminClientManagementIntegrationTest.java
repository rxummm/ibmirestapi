package com.example.ibmirestapi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Client administration and audit export. These tests create rows in the
 * control database and reload the in-memory client registry, so the Spring
 * context is discarded afterwards to give other test classes a clean one.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class AdminClientManagementIntegrationTest {

    private static final String PREFIX = "it-client-";
    private static final String CSV_HEADER =
            "ID,EVENT_TIME,EVENT_TYPE,CLIENT_ID,SERVER_ID,METHOD,URI,STATUS,TRACE_ID,TOOL_NAME,DETAIL,DURATION_MS";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate controlJdbcTemplate;

    @AfterEach
    void cleanUp() {
        controlJdbcTemplate.update("DELETE FROM API_CLIENT_SCOPE WHERE CLIENT_ID LIKE ?", PREFIX + "%");
        controlJdbcTemplate.update("DELETE FROM API_CLIENT_SERVER WHERE CLIENT_ID LIKE ?", PREFIX + "%");
        controlJdbcTemplate.update("DELETE FROM API_CLIENT WHERE CLIENT_ID LIKE ?", PREFIX + "%");
    }

    @Test
    void createdClientCanObtainToken() throws Exception {
        String admin = adminToken();
        String clientId = newClientId();

        String secret = createClient(admin, clientId, List.of("ibmi.read"), List.of("US400CND"));

        requestToken(clientId, secret)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").isNotEmpty());

        // Listed clients never expose the secret.
        mockMvc.perform(get("/api/v1/admin/clients").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].clientId").value(org.hamcrest.Matchers.hasItem(clientId)))
                .andExpect(jsonPath("$.data[0].secretMasked").value("****"));
    }

    @Test
    void rotatedSecretReplacesOldOne() throws Exception {
        String admin = adminToken();
        String clientId = newClientId();
        String oldSecret = createClient(admin, clientId, List.of("ibmi.read"), List.of("US400CND"));

        MvcResult rotated = mockMvc.perform(post("/api/v1/admin/clients/" + clientId + "/rotate-secret")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.clientId").value(clientId))
                .andExpect(jsonPath("$.data.secret").isNotEmpty())
                .andReturn();
        String newSecret = objectMapper.readTree(rotated.getResponse().getContentAsString())
                .get("data").get("secret").asText();
        assertThat(newSecret).isNotEqualTo(oldSecret);

        requestToken(clientId, oldSecret).andExpect(status().isUnauthorized());
        requestToken(clientId, newSecret)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").isNotEmpty());
    }

    @Test
    void disabledClientCannotObtainToken() throws Exception {
        String admin = adminToken();
        String clientId = newClientId();
        String secret = createClient(admin, clientId, List.of("ibmi.read"), List.of("US400CND"));

        mockMvc.perform(patch("/api/v1/admin/clients/" + clientId)
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value("N"));

        requestToken(clientId, secret).andExpect(status().isUnauthorized());

        // DELETE also disables the client.
        String secondId = newClientId();
        String secondSecret = createClient(admin, secondId, List.of("ibmi.read"), List.of("US400CND"));
        mockMvc.perform(delete("/api/v1/admin/clients/" + secondId)
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value("N"));
        requestToken(secondId, secondSecret).andExpect(status().isUnauthorized());
    }

    @Test
    void auditExportReturnsCsvWithHeader() throws Exception {
        String admin = adminToken();

        MvcResult result = mockMvc.perform(get("/api/v1/admin/audit/export")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.parseMediaType("text/csv")))
                .andExpect(header().string("X-Audit-Truncated", "false"))
                .andExpect(header().exists("X-Audit-Total"))
                .andReturn();

        String csv = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).startsWith(CSV_HEADER);

        // Filters are applied: an unknown client yields the header only.
        MvcResult empty = mockMvc.perform(get("/api/v1/admin/audit/export?client=no-such-client")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(empty.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .isEqualTo(CSV_HEADER + "\n");

        mockMvc.perform(get("/api/v1/admin/audit/export"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void clientWritesAreValidated() throws Exception {
        String admin = adminToken();
        String clientId = newClientId();
        createClient(admin, clientId, List.of("ibmi.read"), List.of("US400CND"));

        // Duplicate client id.
        mockMvc.perform(post("/api/v1/admin/clients")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientId", clientId, "scopes", List.of("ibmi.read")))))
                .andExpect(status().isBadRequest());

        // Empty scopes.
        mockMvc.perform(post("/api/v1/admin/clients")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientId", newClientId(), "scopes", List.of()))))
                .andExpect(status().isBadRequest());

        // Unknown server.
        mockMvc.perform(post("/api/v1/admin/clients")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientId", newClientId(), "scopes", List.of("ibmi.read"),
                                "servers", List.of("NO_SUCH_SERVER")))))
                .andExpect(status().isBadRequest());

        // Unknown client on update.
        mockMvc.perform(patch("/api/v1/admin/clients/no-such-client")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isBadRequest());
    }

    private String newClientId() {
        return PREFIX + UUID.randomUUID().toString().substring(0, 8);
    }

    private String createClient(String admin, String clientId, List<String> scopes, List<String> servers)
            throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/admin/clients")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientId", clientId, "scopes", scopes, "servers", servers))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.clientId").value(clientId))
                .andExpect(jsonPath("$.data.secret").isNotEmpty())
                .andReturn();
        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
        return data.get("secret").asText();
    }

    private ResultActions requestToken(String clientId, String secret) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("grant_type", "client_credentials")
                .param("client_id", clientId)
                .param("client_secret", secret)
                .param("scope", "ibmi.read"));
    }

    private String adminToken() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("serverId", "US400CND", "username", "ADMIN",
                                "password", "123"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
