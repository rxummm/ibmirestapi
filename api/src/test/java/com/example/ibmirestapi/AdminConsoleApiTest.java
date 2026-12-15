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

import java.util.Map;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AdminConsoleApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void adminEndpointsRequireAdminToken() throws Exception {
        mockMvc.perform(get("/api/v1/admin/clients"))
                .andExpect(status().isUnauthorized());

        String userToken = userToken();
        mockMvc.perform(get("/api/v1/admin/clients").header("Authorization", bearer(userToken)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanInspectServersClientsAndSystem() throws Exception {
        String token = adminToken();

        mockMvc.perform(get("/api/v1/admin/servers").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].serverId").value("US400CND"))
                .andExpect(jsonPath("$.data[0].password").doesNotExist())
                .andExpect(jsonPath("$.data[0].capabilities").isArray());

        mockMvc.perform(get("/api/v1/admin/clients").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].secretMasked").value("****"))
                .andExpect(jsonPath("$.data[0].secret").doesNotExist());

        mockMvc.perform(get("/api/v1/admin/system").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.javaVersion").isNotEmpty())
                .andExpect(jsonPath("$.data.servers").isArray());
    }

    @Test
    void tokenToolIssuesScopedToken() throws Exception {
        String token = adminToken();

        MvcResult result = mockMvc.perform(post("/api/v1/admin/token-tool")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "clientId", "ai-agent",
                                "scope", "ibmi.read"))))
                .andExpect(status().isOk())
                .andReturn();

        String issued = objectMapper.readTree(result.getResponse().getContentAsString())
                .get("access_token").asText();
        mockMvc.perform(get("/api/v1/servers").header("Authorization", bearer(issued)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/admin/token-tool")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "clientId", "ai-agent",
                                "scope", "ibmi.admin"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INVALID_SCOPE"));
    }

    @Test
    void auditCanBeQueried() throws Exception {
        String token = adminToken();

        mockMvc.perform(get("/api/v1/admin/audit?page=0&size=5").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isArray())
                .andExpect(jsonPath("$.data.totalElements", greaterThanOrEqualTo(1)));
    }

    @Test
    void auditTraceReturnsAllEventsOfOneTraceOldestFirst() throws Exception {
        String token = adminToken();
        String traceId = "trace-api-test";

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(get("/api/v1/servers")
                            .header("Authorization", bearer(token))
                            .header("X-Trace-Id", traceId))
                    .andExpect(status().isOk());
        }

        MvcResult result = mockMvc.perform(get("/api/v1/admin/audit/trace/" + traceId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].TRACE_ID").value(traceId))
                .andExpect(jsonPath("$.data[1].TRACE_ID").value(traceId))
                .andReturn();

        JsonNode events = objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
        String first = events.get(0).get("EVENT_TIME").asText();
        String second = events.get(1).get("EVENT_TIME").asText();
        assertThat(first.compareTo(second)).isLessThanOrEqualTo(0);
    }

    @Test
    void auditTraceRequiresAdminToken() throws Exception {
        mockMvc.perform(get("/api/v1/admin/audit/trace/some-trace"))
                .andExpect(status().isUnauthorized());
    }

    private String adminToken() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serverId", "US400CND",
                                "username", "ADMIN",
                                "password", "123"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    private String userToken() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serverId", "US400CND",
                                "username", "ADMIN",
                                "password", "123"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
