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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Per-user preferences: only the logged-in user's own values are read/written.
 */
@SpringBootTest
@AutoConfigureMockMvc
class UserPreferencesIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    @Qualifier("controlJdbcTemplate")
    private JdbcTemplate controlJdbcTemplate;

    @AfterEach
    void cleanUp() {
        controlJdbcTemplate.update("DELETE FROM USER_PREFERENCE");
    }

    @Test
    void userReadsAndUpdatesOwnPreferences() throws Exception {
        String token = userLogin("USER2", "user2-pass");

        mockMvc.perform(get("/api/v1/user/preferences").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());

        mockMvc.perform(put("/api/v1/user/preferences")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "theme", "dark", "lang", "zh-CN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.theme").value("dark"))
                .andExpect(jsonPath("$.data.lang").value("zh-CN"));

        mockMvc.perform(put("/api/v1/user/preferences")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("theme", "light"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.theme").value("light"))
                .andExpect(jsonPath("$.data.lang").value("zh-CN"));

        // A null value removes the key (raw JSON: the mapper drops null map entries).
        mockMvc.perform(put("/api/v1/user/preferences")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lang\":null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.theme").value("light"))
                .andExpect(jsonPath("$.data.lang").doesNotExist());

        mockMvc.perform(get("/api/v1/user/preferences").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.theme").value("light"));
    }

    @Test
    void preferencesRequireLogin() throws Exception {
        mockMvc.perform(get("/api/v1/user/preferences"))
                .andExpect(status().isUnauthorized());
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
