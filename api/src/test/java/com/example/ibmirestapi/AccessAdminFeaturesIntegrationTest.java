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

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Menu CRUD, approver restriction and notification centre.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AccessAdminFeaturesIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    @Qualifier("controlJdbcTemplate")
    private JdbcTemplate controlJdbcTemplate;

    @BeforeEach
    void setUp() {
        cleanControlTables();
    }

    @AfterEach
    void tearDown() {
        cleanControlTables();
    }

    private void cleanControlTables() {
        // The in-memory control DB is shared by all test classes in this JVM.
        controlJdbcTemplate.update("DELETE FROM NOTIFICATION");
        controlJdbcTemplate.update("DELETE FROM ACCESS_APPROVER");
        controlJdbcTemplate.update("DELETE FROM ACCESS_REQUEST");
        controlJdbcTemplate.update("DELETE FROM ACCESS_GRANT");
        controlJdbcTemplate.update("DELETE FROM MENU WHERE UPPER(MENU_KEY) LIKE 'TEST.MENU.%'");
    }

    @Test
    void menuCrudValidatesParentDuplicatesAndReferences() throws Exception {
        String admin = adminLogin("ADMIN", "123");

        mockMvc.perform(post("/api/v1/admin/access/menus")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("menuKey", "test.menu.parent", "titleKey", "test.parent",
                                "sortNo", 10))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.menuKey").value("test.menu.parent"))
                .andExpect(jsonPath("$.data.zone").value("WORK"));

        // Duplicate key.
        mockMvc.perform(post("/api/v1/admin/access/menus")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("menuKey", "test.menu.parent", "titleKey", "dup"))))
                .andExpect(status().isBadRequest());

        // Unknown parent.
        mockMvc.perform(post("/api/v1/admin/access/menus")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("menuKey", "test.menu.bad", "parentKey", "no.such.menu",
                                "titleKey", "bad"))))
                .andExpect(status().isBadRequest());

        // Child, with zone normalized to upper case.
        mockMvc.perform(post("/api/v1/admin/access/menus")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("menuKey", "test.menu.child", "parentKey", "test.menu.parent",
                                "titleKey", "test.child", "path", "/test", "icon", "X",
                                "sortNo", 20, "zone", "work"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.parentKey").value("test.menu.parent"))
                .andExpect(jsonPath("$.data.zone").value("WORK"));

        // Partial update.
        mockMvc.perform(patch("/api/v1/admin/access/menus/test.menu.child")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("titleKey", "test.child2", "sortNo", 30, "path", "/test2"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.titleKey").value("test.child2"))
                .andExpect(jsonPath("$.data.sortNo").value(30))
                .andExpect(jsonPath("$.data.path").value("/test2"));

        // Parent with a child cannot be deleted.
        mockMvc.perform(delete("/api/v1/admin/access/menus/test.menu.parent")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isBadRequest());

        // A menu referenced by a grant cannot be deleted.
        String grantId = grant(admin, "USER", "USER1", "test.menu.child", "USE");
        mockMvc.perform(delete("/api/v1/admin/access/menus/test.menu.child")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isBadRequest());

        controlJdbcTemplate.update("DELETE FROM ACCESS_GRANT WHERE ID = ?", grantId);
        mockMvc.perform(delete("/api/v1/admin/access/menus/test.menu.child")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/admin/access/menus/test.menu.parent")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk());
    }

    @Test
    void onlyListedApproverCanApproveOrReject() throws Exception {
        String admin = adminLogin("ADMIN", "123");
        String otherAdmin = adminLogin("ADMIN1", "admin-pass");
        String user = userLogin("USER1", "user-pass");

        mockMvc.perform(post("/api/v1/admin/access/approvers")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("scopeType", "ALL", "scopeId", "*",
                                "username", "ADMIN", "remark", "integration test"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("ADMIN"));

        mockMvc.perform(get("/api/v1/admin/access/approvers")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].username", hasItem("ADMIN")));

        String requestId = submit(user, "core.data", "GRANT", "need access");

        // Not in the approver list.
        mockMvc.perform(post("/api/v1/admin/access/requests/" + requestId + "/approve")
                        .header("Authorization", bearer(otherAdmin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"nope\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/admin/access/requests/" + requestId + "/reject")
                        .header("Authorization", bearer(otherAdmin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"nope\"}"))
                .andExpect(status().isForbidden());

        // Listed approver can decide.
        mockMvc.perform(post("/api/v1/admin/access/requests/" + requestId + "/approve")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"ok\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void cannotApproveOwnRequest() throws Exception {
        String admin = adminLogin("ADMIN", "123");
        String adminAsUser = userLogin("ADMIN", "123");

        String requestId = submit(adminAsUser, "core.data", "GRANT", "self");

        mockMvc.perform(post("/api/v1/admin/access/requests/" + requestId + "/approve")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"self\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void approvalCreatesNotificationThatOnlyItsOwnerCanRead() throws Exception {
        String admin = adminLogin("ADMIN", "123");
        String user = userLogin("USER1", "user-pass");
        String otherUser = userLogin("USER2", "user2-pass");

        String requestId = submit(user, "core.data", "GRANT", "need access");
        approve(admin, requestId);

        MvcResult list = mockMvc.perform(get("/api/v1/user/notifications?page=0&size=20")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].readFlag").value("N"))
                .andReturn();
        String notificationId = objectMapper.readTree(list.getResponse().getContentAsString())
                .get("data").get("content").get(0).get("id").asText();

        mockMvc.perform(get("/api/v1/user/notifications/unread-count")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.count").value(1));

        // Someone else's notification id is rejected.
        mockMvc.perform(post("/api/v1/user/notifications/" + notificationId + "/read")
                        .header("Authorization", bearer(otherUser)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/user/notifications/" + notificationId + "/read")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/user/notifications/unread-count")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.count").value(0));

        // A rejection also notifies; read-all clears it.
        String secondRequest = submit(user, "core.query", "GRANT", "another");
        mockMvc.perform(post("/api/v1/admin/access/requests/" + secondRequest + "/reject")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"no\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/user/notifications/read-all")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.updated").value(1));
        mockMvc.perform(get("/api/v1/user/notifications/unread-count")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.count").value(0));
    }

    private void approve(String admin, String id) throws Exception {
        mockMvc.perform(post("/api/v1/admin/access/requests/" + id + "/approve")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"ok\"}"))
                .andExpect(status().isOk());
    }

    private String submit(String user, String menuKey, String type, String reason) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/access/requests")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("menuKey", menuKey, "reason", reason, "requestType", type))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("data").get("ID").asText();
    }

    private String grant(String admin, String subjectType, String subjectId, String menuKey,
                         String cap) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/admin/access/grants")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("subjectType", subjectType, "subjectId", subjectId,
                                "menuKey", menuKey, "cap", cap, "reason", "integration test"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("data").get("id").asText();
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
