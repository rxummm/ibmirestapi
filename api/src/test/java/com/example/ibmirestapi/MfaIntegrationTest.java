package com.example.ibmirestapi;

import com.example.ibmirestapi.security.TotpService;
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

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * TOTP MFA: enrol, verify, login challenge and disable.
 */
@SpringBootTest
@AutoConfigureMockMvc
class MfaIntegrationTest {

    private static final String USER = "USER3";
    private static final String PASSWORD = "user3-pass";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TotpService totpService;

    @Autowired
    @Qualifier("controlJdbcTemplate")
    private JdbcTemplate controlJdbcTemplate;

    @AfterEach
    void cleanUp() {
        // Shared in-memory control DB: never leave a factor enabled for other tests.
        controlJdbcTemplate.update("DELETE FROM USER_MFA");
    }

    @Test
    void totpLoginChallengeFlow() throws Exception {
        String token = token(login(null).andExpect(status().isOk()).andReturn());

        MvcResult enrolled = mockMvc.perform(post("/api/v1/user/mfa/enroll")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.secret").isNotEmpty())
                .andExpect(jsonPath("$.data.otpauthUrl").value(startsWith("otpauth://totp/")))
                .andReturn();
        String secret = objectMapper.readTree(enrolled.getResponse().getContentAsString())
                .get("data").get("secret").asText();

        String code = totpService.code(secret, Instant.now().getEpochSecond());

        // A wrong code does not enable the factor.
        mockMvc.perform(post("/api/v1/user/mfa/verify")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", "abc"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        mockMvc.perform(post("/api/v1/user/mfa/verify")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", code))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true));

        // Login now needs the second factor.
        login(null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
        login("not-a-code")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        String freshCode = totpService.code(secret, Instant.now().getEpochSecond());
        String mfaToken = token(login(freshCode).andExpect(status().isOk()).andReturn());

        mockMvc.perform(post("/api/v1/user/mfa/disable")
                        .header("Authorization", bearer(mfaToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", freshCode))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false));

        // No factor left: the password alone is enough again.
        login(null).andExpect(status().isOk());
    }

    private org.springframework.test.web.servlet.ResultActions login(String otp) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("serverId", "US400CND");
        body.put("username", USER);
        body.put("password", PASSWORD);
        if (otp != null) {
            body.put("otp", otp);
        }
        return mockMvc.perform(post("/api/v1/user/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private String token(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
