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

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 方案 C: an ACTION grant is scoped to one server, so the same token may use
 * {@code orders.export} on US400CND but not on US400HKD.
 */
@SpringBootTest(properties = {
        "app.servers.US400HKD.capabilities=core,customers,orders"
})
@AutoConfigureMockMvc
class ServerScopedPermissionIntegrationTest {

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
        controlJdbcTemplate.update("DELETE FROM ACCESS_GRANT");
    }

    @Test
    void theSameTokenIsAllowedOnOneServerAndDeniedOnAnother() throws Exception {
        String admin = adminLogin();
        grant(admin, "USER", "USER1", "orders.export", "USE", "US400CND");

        String user = userLogin("USER1", "user-pass");
        Jwt jwt = jwtDecoder.decode(user);
        Map<?, ?> perms = jwt.getClaim("perms");

        assertThat(perms).isInstanceOf(Map.class);
        assertThat(permissions(perms, "US400CND", jwt)).contains("orders.export");
        assertThat(permissions(perms, "US400HKD", jwt)).doesNotContain("orders.export");

        mockMvc.perform(get("/api/v1/servers/US400CND/orders/export")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/servers/US400HKD/orders/export")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isForbidden());
    }

    @SuppressWarnings("unchecked")
    private List<String> permissions(Map<?, ?> perms, String serverId, Jwt jwt) {
        Object value = perms.get(serverId);
        // 与运行时一致：没有服务器覆盖项时回退到全局 permissions。
        if (value == null) {
            return jwt.getClaimAsStringList("permissions");
        }
        assertThat(value).isInstanceOf(List.class);
        return (List<String>) value;
    }

    private void grant(String admin, String subjectType, String subjectId, String menuKey,
                       String cap, String serverId) throws Exception {
        mockMvc.perform(post("/api/v1/admin/access/grants")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "subjectType", subjectType,
                                "subjectId", subjectId,
                                "menuKey", menuKey,
                                "serverId", serverId,
                                "cap", cap,
                                "reason", "server scoped permission test"))))
                .andExpect(status().isOk());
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

    private String userLogin(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serverId", "US400CND", "username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
