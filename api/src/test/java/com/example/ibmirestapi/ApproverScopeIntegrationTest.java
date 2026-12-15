package com.example.ibmirestapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The request inbox tells the current administrator whether they are a
 * PRIMARY (GROUP) or FALLBACK (ZONE/ALL) approver, or not listed at all.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ApproverScopeIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    @Qualifier("controlJdbcTemplate")
    private JdbcTemplate controlJdbcTemplate;

    @BeforeEach
    void setUp() {
        clean();
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    private void clean() {
        controlJdbcTemplate.update("DELETE FROM ACCESS_APPROVER");
        controlJdbcTemplate.update("DELETE FROM ACCESS_REQUEST");
        controlJdbcTemplate.update("DELETE FROM ACCESS_GRANT");
        controlJdbcTemplate.update("DELETE FROM MENU WHERE UPPER(MENU_KEY) LIKE 'TEST.SCOPE.%'");
    }

    @Test
    void reportsPrimaryFallbackAndNoScope() throws Exception {
        String admin = adminLogin("ADMIN", "123");
        String otherAdmin = adminLogin("ADMIN1", "admin-pass");
        String user = userLogin("USER1", "user-pass");

        grant(admin, "GROUP", "GRPADMIN", "core.data");
        approver(admin, "GROUP", "GRPADMIN", "ADMIN");
        submit(user, "core.data");

        mockMvc.perform(get("/api/v1/admin/access/requests").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].approverScope").value("PRIMARY"));
        mockMvc.perform(get("/api/v1/admin/access/requests").header("Authorization", bearer(otherAdmin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].approverScope").doesNotExist());

        // A ZONE scope is a fallback, even though a GROUP grant still exists.
        controlJdbcTemplate.update("DELETE FROM ACCESS_APPROVER");
        approver(admin, "ZONE", "WORK", "ADMIN");
        mockMvc.perform(get("/api/v1/admin/access/requests").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].approverScope").value("FALLBACK"));

        // ALL is also a fallback.
        controlJdbcTemplate.update("DELETE FROM ACCESS_APPROVER");
        approver(admin, "ALL", "*", "ADMIN");
        mockMvc.perform(get("/api/v1/admin/access/requests").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].approverScope").value("FALLBACK"));

        // A ZONE that does not match the menu leaves no scope at all.
        controlJdbcTemplate.update("DELETE FROM ACCESS_APPROVER");
        approver(admin, "ZONE", "PUBLIC", "ADMIN");
        mockMvc.perform(get("/api/v1/admin/access/requests").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].approverScope").doesNotExist());
    }

    private void grant(String admin, String subjectType, String subjectId, String menuKey)
            throws Exception {
        mockMvc.perform(post("/api/v1/admin/access/grants")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("subjectType", subjectType, "subjectId", subjectId,
                                "menuKey", menuKey, "cap", "VIEW", "reason", "scope test"))))
                .andExpect(status().isOk());
    }

    private void approver(String admin, String scopeType, String scopeId, String username)
            throws Exception {
        mockMvc.perform(post("/api/v1/admin/access/approvers")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("scopeType", scopeType, "scopeId", scopeId,
                                "username", username))))
                .andExpect(status().isOk());
    }

    private void submit(String user, String menuKey) throws Exception {
        mockMvc.perform(post("/api/v1/user/access/requests")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("menuKey", menuKey, "reason", "scope test"))))
                .andExpect(status().isOk());
    }

    private String adminLogin(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("serverId", "US400CND", "username", username,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    private String userLogin(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("serverId", "US400CND", "username", username,
                                "password", password))))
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
