package com.example.ibmirestapi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Access + refresh token pair: login returns both, refresh rotates them,
 * refresh tokens cannot call business endpoints, and logout revokes them.
 */
@SpringBootTest
@AutoConfigureMockMvc
class UserRefreshTokenIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtDecoder jwtDecoder;

    @Test
    void loginReturnsAccessAndRefreshTokens() throws Exception {
        JsonNode login = login();

        String access = login.get("accessToken").asText();
        String refresh = login.get("refreshToken").asText();
        assertThat(access).isNotBlank();
        assertThat(refresh).isNotBlank().isNotEqualTo(access);
        assertThat(login.get("expiresIn").asLong()).isEqualTo(1800);
        assertThat(login.get("refreshExpiresIn").asLong()).isEqualTo(604800);

        Jwt accessJwt = jwtDecoder.decode(access);
        Jwt refreshJwt = jwtDecoder.decode(refresh);
        assertThat(accessJwt.getClaimAsString("type")).isEqualTo("user");
        assertThat(refreshJwt.getClaimAsString("type")).isEqualTo("refresh");
        assertThat(refreshJwt.getId()).isNotEqualTo(accessJwt.getId());
    }

    @Test
    void refreshTokenRotatesAndOldRefreshTokenStopsWorking() throws Exception {
        String refresh = login().get("refreshToken").asText();

        MvcResult result = mockMvc.perform(post("/api/v1/user/auth/refresh-token")
                        .header("Authorization", bearer(refresh)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.expiresIn").value(1800))
                .andExpect(jsonPath("$.refreshExpiresIn").value(604800))
                .andReturn();

        JsonNode renewed = objectMapper.readTree(result.getResponse().getContentAsString());
        String newAccess = renewed.get("accessToken").asText();
        String newRefresh = renewed.get("refreshToken").asText();
        assertThat(newRefresh).isNotEqualTo(refresh);
        assertThat(jwtDecoder.decode(newAccess).getClaimAsString("type")).isEqualTo("user");

        // Rotation revokes the presented refresh token.
        mockMvc.perform(post("/api/v1/user/auth/refresh-token")
                        .header("Authorization", bearer(refresh)))
                .andExpect(status().isUnauthorized());
        // The rotated one still works.
        mockMvc.perform(post("/api/v1/user/auth/refresh-token")
                        .header("Authorization", bearer(newRefresh)))
                .andExpect(status().isOk());
    }

    @Test
    void refreshTokenCannotAccessBusinessEndpoints() throws Exception {
        String refresh = login().get("refreshToken").asText();

        mockMvc.perform(get("/api/v1/user/menus").header("Authorization", bearer(refresh)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/servers").header("Authorization", bearer(refresh)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refreshTokenCanBeSentInTheBody() throws Exception {
        String refresh = login().get("refreshToken").asText();

        mockMvc.perform(post("/api/v1/user/auth/refresh-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", refresh))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty());
    }

    @Test
    void accessTokenCannotBeUsedAsRefreshToken() throws Exception {
        String access = login().get("accessToken").asText();

        mockMvc.perform(post("/api/v1/user/auth/refresh-token")
                        .header("Authorization", bearer(access)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRevokesAccessAndRefreshTokens() throws Exception {
        JsonNode login = login();
        String access = login.get("accessToken").asText();
        String refresh = login.get("refreshToken").asText();

        mockMvc.perform(post("/api/v1/user/auth/logout")
                        .header("Authorization", bearer(access))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", refresh))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/user/auth/refresh-token")
                        .header("Authorization", bearer(refresh)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/user/auth/me").header("Authorization", bearer(access)))
                .andExpect(status().isUnauthorized());
    }

    private JsonNode login() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serverId", "US400CND",
                                "username", "ADMIN",
                                "password", "123"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
