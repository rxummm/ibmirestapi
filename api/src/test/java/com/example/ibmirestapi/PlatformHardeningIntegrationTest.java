package com.example.ibmirestapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cross-cutting request hardening: permission epoch, idempotency keys and
 * ETag revalidation.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PlatformHardeningIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtDecoder jwtDecoder;

    @Autowired
    @Qualifier("controlJdbcTemplate")
    private JdbcTemplate controlJdbcTemplate;

    @AfterEach
    void cleanUp() {
        // The in-memory control DB is shared by all test classes in this JVM.
        controlJdbcTemplate.update("DELETE FROM ACCESS_GRANT");
        controlJdbcTemplate.update("DELETE FROM IDEMPOTENCY_KEY");
    }

    @Test
    void tokenCarriesThePermissionEpoch() throws Exception {
        String token = userLogin("USER1", "user-pass");
        Jwt jwt = jwtDecoder.decode(token);

        Object pepoch = jwt.getClaim("pepoch");
        assertThat(pepoch).isInstanceOf(Number.class);
    }

    @Test
    void permissionChangeInvalidatesUserTokens() throws Exception {
        String user = userLogin("USER1", "user-pass");
        mockMvc.perform(get("/api/v1/servers").header("Authorization", bearer(user)))
                .andExpect(status().isOk());

        // Any ACCESS_GRANT change moves the epoch forward.
        grant(adminLogin(), "USER", "USER1", "core.home", "USE");

        mockMvc.perform(get("/api/v1/servers").header("Authorization", bearer(user)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value("权限已变更，请重新登录"));

        // Logging in again issues a token with the current epoch.
        String fresh = userLogin("USER1", "user-pass");
        mockMvc.perform(get("/api/v1/servers").header("Authorization", bearer(fresh)))
                .andExpect(status().isOk());
    }

    @Test
    void repeatedIdempotencyKeyIsRejected() throws Exception {
        String admin = adminLogin();
        String key = UUID.randomUUID().toString();
        String body = objectMapper.writeValueAsString(Map.of(
                "subjectType", "USER", "subjectId", "USER8",
                "menuKey", "core.home", "cap", "VIEW", "reason", "idempotency test"));

        mockMvc.perform(post("/api/v1/admin/access/grants")
                        .header("Authorization", bearer(admin))
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/admin/access/grants")
                        .header("Authorization", bearer(admin))
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // A different key is processed normally.
        mockMvc.perform(post("/api/v1/admin/access/grants")
                        .header("Authorization", bearer(admin))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
    }

    @Test
    void getResponsesCarryAnEtagAndSupportRevalidation() throws Exception {
        String admin = adminLogin();

        MvcResult first = mockMvc.perform(get("/api/v1/servers")
                        .header("Authorization", bearer(admin))
                        .header("X-Trace-Id", "etag-trace"))
                .andExpect(status().isOk())
                .andExpect(header().exists("ETag"))
                .andReturn();
        String etag = first.getResponse().getHeader("ETag");
        assertThat(etag).isNotBlank();

        mockMvc.perform(get("/api/v1/servers")
                        .header("Authorization", bearer(admin))
                        .header("X-Trace-Id", "etag-trace")
                        .header("If-None-Match", etag))
                .andExpect(status().isNotModified());
    }

    @Test
    void controlDatabaseHasTheQueryIndexes() {
        java.util.List<String> names = controlJdbcTemplate.queryForList(
                "SELECT INDEX_NAME FROM INFORMATION_SCHEMA.INDEXES", String.class);

        assertThat(names).contains(
                "IDX_ACCESS_GRANT_SUBJECT",
                "IDX_ACCESS_REQUEST_STATUS",
                "IDX_IDEMPOTENCY_CREATED",
                "IDX_AUDIT_LOG_EVENT_TIME",
                "IDX_AUDIT_LOG_CLIENT");
    }

    private String grant(String admin, String subjectType, String subjectId, String menuKey, String cap)
            throws Exception {
        mockMvc.perform(post("/api/v1/admin/access/grants")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "subjectType", subjectType,
                                "subjectId", subjectId,
                                "menuKey", menuKey,
                                "cap", cap,
                                "reason", "hardening test"))))
                .andExpect(status().isOk());
        return subjectId;
    }

    private String adminLogin() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serverId", "US400CND", "username", "ADMIN", "password", "123"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    private String userLogin(String user, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serverId", "US400CND", "username", user, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
