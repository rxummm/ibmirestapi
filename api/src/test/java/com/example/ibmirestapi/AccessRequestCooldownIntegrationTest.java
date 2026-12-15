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

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A rejection blocks a new request for the same user and menu during the
 * cooldown window (app.access.reject-cooldown-days, 7 by default).
 */
@SpringBootTest
@AutoConfigureMockMvc
class AccessRequestCooldownIntegrationTest {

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
    }

    @Test
    void rejectedRequestBlocksTheSameMenuDuringCooldown() throws Exception {
        String admin = adminLogin();
        String user = userLogin();

        String rejected = submit(user, "core.data");
        mockMvc.perform(post("/api/v1/admin/access/requests/" + rejected + "/reject")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"no\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/user/access/requests")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("menuKey", "core.data", "reason", "again"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message", containsString("\u5269\u4f59")))
                .andExpect(jsonPath("$.message", containsString("7")));

        // Another menu is unaffected.
        submit(user, "core.query");

        // Once the cooldown has elapsed the menu can be requested again.
        controlJdbcTemplate.update("UPDATE ACCESS_REQUEST SET DECIDED_AT = ? WHERE ID = ?",
                Timestamp.from(Instant.now().minus(8, ChronoUnit.DAYS)), rejected);
        submit(user, "core.data");
    }

    private String submit(String user, String menuKey) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/access/requests")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("menuKey", menuKey, "reason", "cooldown test"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("data").get("ID").asText();
    }

    private String adminLogin() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("serverId", "US400CND", "username", "ADMIN",
                                "password", "123"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    private String userLogin() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("serverId", "US400CND", "username", "USER1",
                                "password", "user-pass"))))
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
