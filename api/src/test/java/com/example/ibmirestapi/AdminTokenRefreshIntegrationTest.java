package com.example.ibmirestapi;

import com.example.ibmirestapi.config.AdminProperties;
import com.example.ibmirestapi.config.ServerProperties;
import com.example.ibmirestapi.control.AccessEpochService;
import com.example.ibmirestapi.security.TokenService;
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

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Admin token refresh: the subject is preserved while the token is
 * re-signed with a fresh id/expiry/permission epoch.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AdminTokenRefreshIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtDecoder jwtDecoder;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private AccessEpochService accessEpochService;

    @Autowired
    private AdminProperties adminProperties;

    @Autowired
    private ServerProperties serverProperties;

    @Test
    void refreshKeepsSubjectAndRotatesTokenId() throws Exception {
        String original = adminLogin();
        Jwt originalJwt = jwtDecoder.decode(original);

        MvcResult result = mockMvc.perform(post("/api/v1/admin/auth/refresh")
                        .header("Authorization", bearer(original)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.username").value("ADMIN"))
                .andExpect(jsonPath("$.serverId").value("US400CND"))
                .andExpect(jsonPath("$.scope").value("ibmi.admin ibmi.read"))
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        Jwt refreshed = jwtDecoder.decode(body.get("accessToken").asText());

        assertThat(refreshed.getSubject()).isEqualTo(originalJwt.getSubject());
        assertThat(refreshed.getId()).isNotEqualTo(originalJwt.getId());
        assertThat(refreshed.getExpiresAt()).isAfter(originalJwt.getIssuedAt());
        assertThat(refreshed.getClaimAsString("type")).isEqualTo("admin");
        assertThat(refreshed.getClaimAsStringList("permissions")).contains("*");
        assertThat(refreshed.getClaimAsStringList("servers"))
                .containsExactlyInAnyOrderElementsOf(serverProperties.getServers().keySet());
        assertThat(((Number) refreshed.getClaim("pepoch")).longValue())
                .isEqualTo(accessEpochService.currentEpoch());
    }

    @Test
    void refreshWithoutTokenIsUnauthorized() throws Exception {
        mockMvc.perform(post("/api/v1/admin/auth/refresh"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refreshRejectsUserToken() throws Exception {
        MvcResult login = mockMvc.perform(post("/api/v1/user/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serverId", "US400CND",
                                "username", "ADMIN",
                                "password", "123"))))
                .andExpect(status().isOk())
                .andReturn();
        String userToken = objectMapper.readTree(login.getResponse().getContentAsString())
                .get("accessToken").asText();

        mockMvc.perform(post("/api/v1/admin/auth/refresh")
                        .header("Authorization", bearer(userToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    /**
     * The refresh endpoint itself is exempt from the permission-epoch check,
     * like the other self-service endpoints, so a stale admin token can still
     * obtain a fresh one.
     */
    @Test
    void refreshAcceptsAdminTokenWithOutdatedPermissionEpoch() throws Exception {
        long staleEpoch = accessEpochService.currentEpoch() - 1;
        String staleToken = tokenService.encodeToken(
                "ADMIN",
                List.of("ibmi.admin", "ibmi.read"),
                List.of("US400CND"),
                adminProperties.getJwtTtl(),
                Map.of("type", "admin", "auth_server", "US400CND",
                        "permissions", List.of("*"), "pepoch", staleEpoch));
        assertThat(((Number) jwtDecoder.decode(staleToken).getClaim("pepoch")).longValue())
                .isEqualTo(staleEpoch);

        mockMvc.perform(post("/api/v1/admin/auth/refresh")
                        .header("Authorization", bearer(staleToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    private String adminLogin() throws Exception {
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

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
