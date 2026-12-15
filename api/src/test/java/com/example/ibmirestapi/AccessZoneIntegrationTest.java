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

import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * PUBLIC/WORK zone split: PUBLIC menus are always usable, WORK menus are the
 * only requestable ones, and a menu must share its parent's ZONE.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AccessZoneIntegrationTest {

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
        controlJdbcTemplate.update("DELETE FROM MENU WHERE UPPER(MENU_KEY) LIKE 'TEST.ZONE.%'");
    }

    @Test
    void publicMenusAreAlwaysUsableAndNotRequestable() throws Exception {
        String admin = adminLogin();
        String user = userLogin();

        createMenu(admin, menu("test.zone.public", null, "PUBLIC", 1000));
        grant(admin, "EVERYONE", "*", "core.home", "USE");

        mockMvc.perform(get("/api/v1/user/menus").header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].menuKey", hasItem("test.zone.public")))
                .andExpect(jsonPath("$.data[?(@.menuKey == 'test.zone.public')].level", hasItem(2)));

        mockMvc.perform(get("/api/v1/user/access/catalog").header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].menuKey", hasItem("core.data")))
                .andExpect(jsonPath("$.data[*].menuKey", not(hasItem("test.zone.public"))));
    }

    @Test
    void menuZoneMustMatchParentAndChildren() throws Exception {
        String admin = adminLogin();

        createMenu(admin, menu("test.zone.parent", null, "WORK", 10));
        // New child in another zone is rejected.
        mockMvc.perform(post("/api/v1/admin/access/menus")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(menu("test.zone.child", "test.zone.parent", "PUBLIC", 20))))
                .andExpect(status().isBadRequest());
        createMenu(admin, menu("test.zone.child", "test.zone.parent", "WORK", 20));

        // Moving the parent or the child alone would split the pair.
        mockMvc.perform(patch("/api/v1/admin/access/menus/test.zone.parent")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("zone", "PUBLIC"))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch("/api/v1/admin/access/menus/test.zone.child")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("zone", "PUBLIC"))))
                .andExpect(status().isBadRequest());

        // Detach, switch the parent, then re-attach the child in the same zone.
        mockMvc.perform(patch("/api/v1/admin/access/menus/test.zone.child")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("parentKey", ""))))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/v1/admin/access/menus/test.zone.parent")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("zone", "PUBLIC"))))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/v1/admin/access/menus/test.zone.child")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("parentKey", "test.zone.parent", "zone", "PUBLIC"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.zone").value("PUBLIC"));

        // Only PUBLIC and WORK are valid zones.
        mockMvc.perform(post("/api/v1/admin/access/menus")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(menu("test.zone.other", null, "ADMIN", 30))))
                .andExpect(status().isBadRequest());
    }

    private Map<String, Object> menu(String key, String parent, String zone, int sortNo) {
        Map<String, Object> menu = new LinkedHashMap<>();
        menu.put("menuKey", key);
        if (parent != null) {
            menu.put("parentKey", parent);
        }
        menu.put("titleKey", key);
        menu.put("zone", zone);
        menu.put("sortNo", sortNo);
        return menu;
    }

    private void createMenu(String admin, Map<String, Object> menu) throws Exception {
        mockMvc.perform(post("/api/v1/admin/access/menus")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(menu)))
                .andExpect(status().isOk());
    }

    private void grant(String admin, String subjectType, String subjectId, String menuKey,
                       String cap) throws Exception {
        mockMvc.perform(post("/api/v1/admin/access/grants")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("subjectType", subjectType, "subjectId", subjectId,
                                "menuKey", menuKey, "cap", cap, "reason", "zone test"))))
                .andExpect(status().isOk());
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
