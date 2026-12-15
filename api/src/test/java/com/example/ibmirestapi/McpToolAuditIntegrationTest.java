package com.example.ibmirestapi;

import com.example.ibmirestapi.web.TraceFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * X-MCP-Tool is validated by TraceFilter, carried through the request and
 * persisted in the audit log.
 */
@SpringBootTest
@AutoConfigureMockMvc
class McpToolAuditIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    @Qualifier("auditJdbcTemplate")
    private JdbcTemplate auditJdbcTemplate;

    @Test
    void validToolHeaderIsAuditedAndReturnedByTrace() throws Exception {
        String admin = adminToken();
        String traceId = "mcp-tool-" + UUID.randomUUID();

        mockMvc.perform(get("/api/v1/servers")
                        .header("Authorization", bearer(admin))
                        .header(TraceFilter.MCP_TOOL_HEADER, "orders.list")
                        .header("X-Trace-Id", traceId))
                .andExpect(status().isOk());

        assertThat(toolOf(traceId)).isEqualTo("orders.list");

        mockMvc.perform(get("/api/v1/admin/audit/trace/" + traceId)
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].TOOL_NAME").value("orders.list"));
    }

    @Test
    void invalidToolHeaderIsIgnored() throws Exception {
        String admin = adminToken();
        String traceId = "mcp-tool-invalid-" + UUID.randomUUID();

        mockMvc.perform(get("/api/v1/servers")
                        .header("Authorization", bearer(admin))
                        .header(TraceFilter.MCP_TOOL_HEADER, "not a tool")
                        .header("X-Trace-Id", traceId))
                .andExpect(status().isOk());

        assertThat(toolOf(traceId)).isNull();
    }

    @Test
    void csvExportContainsTheToolNameColumn() throws Exception {
        String admin = adminToken();
        String traceId = "mcp-tool-csv-" + UUID.randomUUID();

        mockMvc.perform(get("/api/v1/servers")
                        .header("Authorization", bearer(admin))
                        .header(TraceFilter.MCP_TOOL_HEADER, "servers.list")
                        .header("X-Trace-Id", traceId))
                .andExpect(status().isOk());

        MvcResult result = mockMvc.perform(get("/api/v1/admin/audit/export")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andReturn();

        String csv = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).startsWith("ID,EVENT_TIME,EVENT_TYPE,CLIENT_ID,SERVER_ID,METHOD,URI,STATUS,"
                + "TRACE_ID,TOOL_NAME,DETAIL,DURATION_MS");
        String row = csv.lines().filter(line -> line.contains(traceId)).findFirst().orElse("");
        assertThat(row).contains("servers.list");
    }

    private String toolOf(String traceId) {
        return auditJdbcTemplate.queryForObject(
                "SELECT TOOL_NAME FROM AUDIT_LOG WHERE TRACE_ID = ?", String.class, traceId);
    }

    private String adminToken() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serverId", "US400CND", "username", "ADMIN", "password", "123"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
