package com.example.ibmirestapi;

import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.ibmi.CommandWhitelist;
import com.example.ibmirestapi.ibmi.Jt400CommandService;
import com.example.ibmirestapi.ibmi.Jt400ProgramService;
import com.example.ibmirestapi.ibmi.ProgramWhitelist;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * jt400 whitelist administration: control-database priority, configuration
 * fallback, cache invalidation, admin scope and audit trail.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class Jt400WhitelistAdminIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate controlJdbcTemplate;

    @Autowired
    private CommandWhitelist commandWhitelist;

    @Autowired
    private ProgramWhitelist programWhitelist;

    @Autowired
    private Jt400CommandService commandService;

    @Autowired
    private Jt400ProgramService programService;

    @AfterEach
    void cleanUp() {
        controlJdbcTemplate.update("DELETE FROM COMMAND_WHITELIST");
        controlJdbcTemplate.update("DELETE FROM PROGRAM_WHITELIST");
        commandWhitelist.setAllowed(new ArrayList<>());
        programWhitelist.setAllowed(new ArrayList<>());
        commandWhitelist.invalidateCache();
        programWhitelist.invalidateCache();
    }

    @Test
    void adminCanManageCommandWhitelistAndChangesAreAudited() throws Exception {
        String admin = adminToken();
        String unique = UUID.randomUUID().toString().substring(0, 8);
        String pattern = "DLYJOB JOB(" + unique + ")";
        String remark = "test-" + unique;

        MvcResult created = mockMvc.perform(post("/api/v1/admin/jt400/commands")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("pattern", pattern, "remark", remark))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pattern").value(pattern))
                .andExpect(jsonPath("$.data.remark").value(remark))
                .andExpect(jsonPath("$.data.enabled").value("Y"))
                .andReturn();
        String id = objectMapper.readTree(created.getResponse().getContentAsString())
                .path("data").path("id").asText();

        // Duplicate patterns (also case-insensitive) are rejected.
        mockMvc.perform(post("/api/v1/admin/jt400/commands")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("pattern", pattern.toLowerCase()))))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/admin/jt400/commands")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)));

        mockMvc.perform(delete("/api/v1/admin/jt400/commands/" + id)
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(true));

        assertThat(auditCount("JT400_COMMAND_ADD", "remark=" + remark)).isEqualTo(1);
        assertThat(auditCount("JT400_COMMAND_DELETE", "remark=" + remark)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM COMMAND_WHITELIST")).isZero();
    }

    @Test
    void adminCanManageProgramWhitelistAndChangesAreAudited() throws Exception {
        String admin = adminToken();
        String unique = UUID.randomUUID().toString().substring(0, 8);
        String path = "/QSYS.LIB/TESTLIB.LIB/PGM" + unique + ".PGM";
        String remark = "prog-" + unique;

        MvcResult created = mockMvc.perform(post("/api/v1/admin/jt400/programs")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("programPath", path, "remark", remark))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.programPath").value(path))
                .andReturn();
        String id = objectMapper.readTree(created.getResponse().getContentAsString())
                .path("data").path("id").asText();

        mockMvc.perform(get("/api/v1/admin/jt400/programs")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)));

        mockMvc.perform(delete("/api/v1/admin/jt400/programs/" + id)
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk());

        assertThat(auditCount("JT400_PROGRAM_ADD", "remark=" + remark)).isEqualTo(1);
        assertThat(auditCount("JT400_PROGRAM_DELETE", "remark=" + remark)).isEqualTo(1);
    }

    @Test
    void jt400AdminEndpointsRequireAdminScope() throws Exception {
        mockMvc.perform(get("/api/v1/admin/jt400/commands"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/admin/jt400/commands")
                        .header("Authorization", bearer(userToken())))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/admin/jt400/commands")
                        .header("Authorization", bearer(userToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("pattern", "DLYJOB"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void controlDatabaseTakesPriorityOverConfigurationAndInvalidationRefreshesCache() {
        commandWhitelist.setAllowed(List.of("CONFIGCMD"));
        commandWhitelist.invalidateCache();
        assertThat(commandWhitelist.isAllowed("CONFIGCMD")).isTrue();

        insertCommand("DBONLY");
        // Cached fallback is still in effect until the cache is invalidated.
        assertThat(commandWhitelist.isAllowed("DBONLY")).isFalse();

        commandWhitelist.invalidateCache();
        assertThat(commandWhitelist.isAllowed("DBONLY")).isTrue();
        assertThat(commandWhitelist.isAllowed("CONFIGCMD")).isFalse();
    }

    @Test
    void programWhitelistFallsBackToConfigurationWhenTheTableIsEmpty() {
        programWhitelist.setAllowed(List.of("/QSYS.LIB/CFG.LIB/CFG.PGM"));
        programWhitelist.invalidateCache();

        assertThat(programWhitelist.isAllowed("/QSYS.LIB/CFG.LIB/CFG.PGM")).isTrue();
        assertThat(programWhitelist.isAllowed("/QSYS.LIB/OTHER.LIB/OTHER.PGM")).isFalse();
    }

    @Test
    void commandAndProgramServicesRejectNonWhitelistedValues() {
        assertThatThrownBy(() -> commandService.run("US400CND", "DLYJOB"))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));

        assertThatThrownBy(() -> programService.call("US400CND", "/QSYS.LIB/X.LIB/X.PGM", null))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    }

    private void insertCommand(String pattern) {
        controlJdbcTemplate.update(
                "INSERT INTO COMMAND_WHITELIST (ID, COMMAND_PATTERN, ENABLED, REMARK, CREATED_BY, CREATED_AT)"
                        + " VALUES (?,?, 'Y', NULL, 'TEST', CURRENT_TIMESTAMP)",
                UUID.randomUUID().toString(), pattern);
    }

    private int auditCount(String eventType, String detailFragment) {
        return count("SELECT COUNT(*) FROM AUDIT_LOG WHERE EVENT_TYPE = ? AND DETAIL LIKE ?",
                eventType, "%" + detailFragment + "%");
    }

    private int count(String sql, Object... args) {
        Integer count = controlJdbcTemplate.queryForObject(sql, Integer.class, args);
        return count == null ? 0 : count;
    }

    private String adminToken() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("serverId", "US400CND", "username", "ADMIN", "password", "123"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String userToken() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("serverId", "US400CND", "username", "ADMIN", "password", "123"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
