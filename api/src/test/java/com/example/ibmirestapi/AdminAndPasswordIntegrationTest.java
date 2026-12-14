package com.example.ibmirestapi;

import com.example.ibmirestapi.security.IbmAuthenticator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AdminAndPasswordIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private IbmAuthenticator ibmAuthenticator;

    @Test
    void loginPageCanListServersWithoutToken() throws Exception {
        mockMvc.perform(get("/api/v1/admin/auth/servers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].serverId").value("US400CND"));
    }

    @Test
    void adminLoginReturnsAdminToken() throws Exception {
        String token = adminLogin("ADMIN1", "admin-pass", "US400CND");

        mockMvc.perform(get("/api/v1/admin/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("ADMIN1"))
                .andExpect(jsonPath("$.data.servers", hasItems("US400CND", "US400HKD", "US400CN", "US400HK")));

        // 管理 token 也要能访问只读数据接口
        mockMvc.perform(get("/api/v1/servers").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void validIbmUserCanLogin() throws Exception {
        // 管理台只对管理员开放由部署/网络控制，登录本身只验证 IBM i 账号。
        mockMvc.perform(post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("USER1", "user-pass", "US400CND")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        mockMvc.perform(post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("ADMIN1", "wrong-password", "US400CND")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void adminResetsAnotherUsersPassword() throws Exception {
        String token = adminLogin("ADMIN1", "admin-pass", "US400CND");

        mockMvc.perform(post("/api/v1/admin/servers/US400CND/users/USER2/password-reset")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "newPassword", "new-pass-2",
                                "confirmPassword", "new-pass-2",
                                "reason", "ticket-1"))))
                .andExpect(status().isOk());

        assertThatCode(() -> ibmAuthenticator.authenticate("US400CND", "USER2", "new-pass-2".toCharArray()))
                .doesNotThrowAnyException();

        mockMvc.perform(post("/api/v1/admin/servers/US400CND/users/QSECOFR/password-reset")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "newPassword", "new-pass-9",
                                "confirmPassword", "new-pass-9",
                                "reason", "ticket-2"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("RESET_NOT_ALLOWED"));
    }

    @Test
    void userChangesOwnPasswordWithCurrentPassword() throws Exception {
        String serviceToken = serviceToken();

        mockMvc.perform(post("/api/v1/auth/password")
                        .header("Authorization", "Bearer " + serviceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serverId", "US400CND",
                                "username", "USER3",
                                "currentPassword", "user3-pass",
                                "newPassword", "user3-new",
                                "confirmPassword", "user3-new"))))
                .andExpect(status().isOk());

        assertThatCode(() -> ibmAuthenticator.authenticate("US400CND", "USER3", "user3-new".toCharArray()))
                .doesNotThrowAnyException();

        mockMvc.perform(post("/api/v1/auth/password")
                        .header("Authorization", "Bearer " + serviceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serverId", "US400CND",
                                "username", "USER3",
                                "currentPassword", "wrong-password",
                                "newPassword", "user3-other",
                                "confirmPassword", "user3-other"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    private String adminLogin(String user, String password, String serverId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(user, password, serverId)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String loginJson(String user, String password, String serverId) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "serverId", serverId,
                "username", user,
                "password", password));
    }

    private String serviceToken() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "client_credentials")
                        .param("client_id", "ibmiops")
                        .param("client_secret", "change-me-iops")
                        .param("scope", "ibmi.read"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("access_token").asText();
    }
}
