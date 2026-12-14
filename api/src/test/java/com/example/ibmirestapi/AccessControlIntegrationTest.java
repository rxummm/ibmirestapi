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

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.auth.user-groups.USER1=GRPTEST")
@AutoConfigureMockMvc
class AccessControlIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    @Qualifier("controlJdbcTemplate")
    private JdbcTemplate controlJdbcTemplate;

    @AfterEach
    void cleanUp() {
        // The in-memory control DB is shared by all test classes in this JVM.
        controlJdbcTemplate.update("DELETE FROM ACCESS_REQUEST");
        controlJdbcTemplate.update("DELETE FROM ACCESS_GRANT");
    }

    @Test
    void menuLevelsFollowEveryoneGroupAndUserGrants() throws Exception {
        String admin = adminLogin();
        String user = userLogin("USER1", "user-pass");

        // No grants yet: capability fallback, everything usable.
        mockMvc.perform(get("/api/v1/user/menus").header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].menuKey", hasItem("orders.list")));

        // Activate the ACL with an EVERYONE baseline for one menu.
        String everyoneGrant = grant(admin, "EVERYONE", "*", "core.home", "USE", null);
        mockMvc.perform(get("/api/v1/user/menus").header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].menuKey").value("core.home"))
                .andExpect(jsonPath("$.data[0].level").value(2));

        // Group grant: visible but needs authorization.
        grant(admin, "GROUP", "GRPTEST", "orders.list", "VIEW", null);
        mockMvc.perform(get("/api/v1/user/menus").header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[1].menuKey").value("orders.list"))
                .andExpect(jsonPath("$.data[1].level").value(1));

        // Personal NONE overrides the group grant.
        String userGrant = grant(admin, "USER", "USER1", "orders.list", "NONE", null);
        mockMvc.perform(get("/api/v1/user/menus").header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].menuKey").value("core.home"));

        // Revoking the personal grant restores the group level.
        mockMvc.perform(post("/api/v1/admin/access/grants/" + userGrant + "/revoke")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/user/menus").header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[1].menuKey").value("orders.list"))
                .andExpect(jsonPath("$.data[1].level").value(1));

        mockMvc.perform(get("/api/v1/admin/access/grants").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].SUBJECT_TYPE", hasItem("GROUP")));
    }

    @Test
    void loginScopesFollowMenuLevels() throws Exception {
        String admin = adminLogin();
        grant(admin, "EVERYONE", "*", "core.home", "USE", null);
        grant(admin, "USER", "USER1", "orders.list", "VIEW", null);

        String user = userLogin("USER1", "user-pass");

        // 菜单只有 VIEW：登录 token 不含 orders.read，接口层同样拒绝。
        mockMvc.perform(get("/api/v1/servers/US400CND/orders").header("Authorization", bearer(user)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanBatchGrant() throws Exception {
        String admin = adminLogin();

        mockMvc.perform(post("/api/v1/admin/access/grants/batch")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "subjectType", "GROUP",
                                "subjectIds", java.util.List.of("GRP1", "GRP2"),
                                "menuKeys", java.util.List.of("core.home", "core.data"),
                                "cap", "VIEW",
                                "reason", "batch"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.count").value(4));

        mockMvc.perform(get("/api/v1/admin/access/grants").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(4)));
    }

    @Test
    void userCanRequestAccessAndAdminCanApprove() throws Exception {
        String admin = adminLogin();
        String user = userLogin("USER1", "user-pass");
        grant(admin, "EVERYONE", "*", "core.home", "USE", null);

        mockMvc.perform(get("/api/v1/user/access/catalog").header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].menuKey", hasItem("core.data")));

        MvcResult submitted = mockMvc.perform(post("/api/v1/user/access/requests")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "menuKey", "core.data",
                                "reason", "need data view"))))
                .andExpect(status().isOk())
                .andReturn();
        String requestId = objectMapper.readTree(submitted.getResponse().getContentAsString())
                .get("data").get("ID").asText();

        // Duplicate pending request is rejected.
        mockMvc.perform(post("/api/v1/user/access/requests")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "menuKey", "core.data",
                                "reason", "again"))))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/admin/access/requests").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].ID", hasItem(requestId)));

        mockMvc.perform(post("/api/v1/admin/access/requests/" + requestId + "/approve")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"ok\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/user/menus").header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[1].menuKey").value("core.data"))
                .andExpect(jsonPath("$.data[1].level").value(2));
    }

    @Test
    void userCanCancelRequestAndRequestRevoke() throws Exception {
        String admin = adminLogin();
        String user = userLogin("USER1", "user-pass");
        grant(admin, "EVERYONE", "*", "core.home", "USE", null);

        String pending = requestAccess(user, "core.data", "GRANT", "need");
        mockMvc.perform(post("/api/v1/user/access/requests/" + pending + "/cancel")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/admin/access/requests").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].ID", not(hasItem(pending))));

        String grantRequest = requestAccess(user, "core.data", "GRANT", "need again");
        approve(admin, grantRequest);
        mockMvc.perform(get("/api/v1/user/access/granted").header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].menuKey", hasItem("core.data")));

        String revokeRequest = requestAccess(user, "core.data", "REVOKE", "no longer needed");
        approve(admin, revokeRequest);

        mockMvc.perform(get("/api/v1/user/access/granted").header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].menuKey", not(hasItem("core.data"))));
        mockMvc.perform(get("/api/v1/user/menus").header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].menuKey", not(hasItem("core.data"))));
    }

    private String requestAccess(String user, String menuKey, String type, String reason) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/access/requests")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "menuKey", menuKey,
                                "reason", reason,
                                "requestType", type))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("data").get("ID").asText();
    }

    private void approve(String admin, String id) throws Exception {
        mockMvc.perform(post("/api/v1/admin/access/requests/" + id + "/approve")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"ok\"}"))
                .andExpect(status().isOk());
    }

    private String grant(String admin, String subjectType, String subjectId, String menuKey,
                         String cap, String expiry) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/admin/access/grants")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "subjectType", subjectType,
                                "subjectId", subjectId,
                                "menuKey", menuKey,
                                "cap", cap,
                                "reason", "integration test"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("data").get("id").asText();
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

    private String userLogin(String user, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serverId", "US400CND",
                                "username", user,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
