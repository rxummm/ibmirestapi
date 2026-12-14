package com.example.ibmirestapi;

import com.example.ibmirestapi.security.IbmAuthenticator;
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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class UserPortalIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private IbmAuthenticator ibmAuthenticator;

    @Autowired
    private JwtDecoder jwtDecoder;

    @Test
    void loginRequiresValidIbmCredentials() throws Exception {
        mockMvc.perform(post("/api/v1/user/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("US400CN", "ADMIN", "123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.serverId").value("US400CN"));

        mockMvc.perform(post("/api/v1/user/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("US400CN", "ADMIN", "wrong")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void menusFollowServerCapabilities() throws Exception {
        String cnd = userLogin("US400CND", "ADMIN", "123");
        mockMvc.perform(get("/api/v1/user/menus").header("Authorization", bearer(cnd)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].menuKey", hasItems("core.home", "orders.list")))
                .andExpect(jsonPath("$.data[*].menuKey", not(hasItem("customers.list"))));

        String hkd = userLogin("US400HKD", "ADMIN", "123");
        mockMvc.perform(get("/api/v1/user/menus").header("Authorization", bearer(hkd)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].menuKey", hasItems("customers.list")))
                .andExpect(jsonPath("$.data[*].menuKey", not(hasItem("orders.list"))));
    }

    @Test
    void userCanChangeOwnPassword() throws Exception {
        String token = userLogin("US400CND", "USER4", "user4-pass");

        mockMvc.perform(post("/api/v1/user/auth/password")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "currentPassword", "user4-pass",
                                "newPassword", "user4-new",
                                "confirmPassword", "user4-new"))))
                .andExpect(status().isOk());

        assertThatCode(() -> ibmAuthenticator.authenticate("US400CND", "USER4", "user4-new".toCharArray()))
                .doesNotThrowAnyException();

        mockMvc.perform(post("/api/v1/user/auth/password")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "currentPassword", "wrong",
                                "newPassword", "user4-other",
                                "confirmPassword", "user4-other"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void userCanChangePasswordWithoutCurrentPassword() throws Exception {
        String token = userLogin("US400CND", "USER5", "user5-pass");

        mockMvc.perform(post("/api/v1/user/auth/password")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "newPassword", "user5-new",
                                "confirmPassword", "user5-new"))))
                .andExpect(status().isOk());

        assertThatCode(() -> ibmAuthenticator.authenticate("US400CND", "USER5", "user5-new".toCharArray()))
                .doesNotThrowAnyException();
    }

    @Test
    void userTokenCannotResetOtherPasswords() throws Exception {
        String token = userLogin("US400CND", "ADMIN", "123");

        mockMvc.perform(post("/api/v1/admin/servers/US400CND/users/USER2/password-reset")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "newPassword", "hacked",
                                "confirmPassword", "hacked",
                                "reason", "no"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void accessCatalogIsEmptyWhileAclIsNotConfigured() throws Exception {
        String token = userLogin("US400CND", "ADMIN", "123");

        mockMvc.perform(get("/api/v1/user/access/catalog").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    void menusRequireLogin() throws Exception {
        mockMvc.perform(get("/api/v1/user/menus"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refreshReissuesTokenWithSameSubjectAndNewJti() throws Exception {
        String token = userLogin("US400CND", "ADMIN", "123");
        Jwt before = jwtDecoder.decode(token);

        MvcResult result = mockMvc.perform(post("/api/v1/user/auth/refresh")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(1800))
                .andExpect(jsonPath("$.username").value("ADMIN"))
                .andExpect(jsonPath("$.serverId").value("US400CND"))
                .andExpect(jsonPath("$.permissions").isArray())
                .andReturn();

        String refreshed = objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
        Jwt after = jwtDecoder.decode(refreshed);

        assertThat(after.getSubject()).isEqualTo(before.getSubject());
        assertThat(after.getId()).isNotEqualTo(before.getId());
        assertThat(after.getClaimAsString("type")).isEqualTo("user");
        assertThat(after.getClaimAsStringList("permissions")).isNotEmpty();
    }

    @Test
    void refreshRequiresToken() throws Exception {
        mockMvc.perform(post("/api/v1/user/auth/refresh"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminTokenCannotRefreshUserSession() throws Exception {
        String adminToken = adminLogin("US400CND", "ADMIN", "123");

        mockMvc.perform(post("/api/v1/user/auth/refresh")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    private String adminLogin(String serverId, String user, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serverId", serverId,
                                "username", user,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    private String userLogin(String serverId, String user, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(serverId, user, password)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    private String loginJson(String serverId, String user, String password) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "serverId", serverId,
                "username", user,
                "password", password));
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
