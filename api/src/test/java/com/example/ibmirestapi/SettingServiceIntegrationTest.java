package com.example.ibmirestapi;

import com.example.ibmirestapi.control.SettingService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Runtime settings: control-database values override the configured defaults,
 * the 30-second cache is invalidated explicitly, invalid values fall back, and
 * the admin API is scope-protected and audited.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SettingServiceIntegrationTest {

    private static final String INT_KEY = SettingService.RATE_LIMIT_REQUESTS_PER_MINUTE;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SettingService settingService;

    @Autowired
    @Qualifier("controlJdbcTemplate")
    private JdbcTemplate controlJdbcTemplate;

    @Autowired
    @Qualifier("controlDataSource")
    private DataSource controlDataSource;

    @BeforeEach
    void setUp() {
        resetSettings();
    }

    @AfterEach
    void tearDown() {
        resetSettings();
    }

    @Test
    void databaseValueOverridesDefaultAndInvalidationRefreshesTheCache() {
        assertThat(settingService.getInt(INT_KEY, 111)).isEqualTo(600);

        controlJdbcTemplate.update(
                "UPDATE APP_SETTING SET SETTING_VALUE = '42' WHERE SETTING_KEY = ?", INT_KEY);

        // The 30-second snapshot is still in effect.
        assertThat(settingService.getInt(INT_KEY, 111)).isEqualTo(600);

        settingService.invalidate();
        assertThat(settingService.getInt(INT_KEY, 111)).isEqualTo(42);
    }

    @Test
    void missingKeysAndUnparseableValuesFallBackToTheGivenDefault() {
        settingService.invalidate();
        assertThat(settingService.getInt("test.missing", 7)).isEqualTo(7);
        assertThat(settingService.getString("test.missing", "fallback")).isEqualTo("fallback");

        controlJdbcTemplate.update(
                "UPDATE APP_SETTING SET SETTING_VALUE = 'not-a-number' WHERE SETTING_KEY = ?", INT_KEY);
        settingService.invalidate();

        assertThat(settingService.getInt(INT_KEY, 1234)).isEqualTo(1234);
    }

    @Test
    void typedGettersParseStoredValues() {
        insert("test.typed.int", "15", "int");
        insert("test.typed.long", "9999999999", "long");
        insert("test.typed.double", "0.25", "double");
        insert("test.typed.boolean", "true", "boolean");
        insert("test.typed.duration", "90s", "duration");
        insert("test.typed.iso-duration", "PT2M", "duration");
        insert("test.typed.string", "hello", "string");
        settingService.invalidate();

        assertThat(settingService.getInt("test.typed.int", -1)).isEqualTo(15);
        assertThat(settingService.getLong("test.typed.long", -1)).isEqualTo(9_999_999_999L);
        assertThat(settingService.getDouble("test.typed.double", -1)).isEqualTo(0.25);
        assertThat(settingService.getBoolean("test.typed.boolean", false)).isTrue();
        assertThat(settingService.getDuration("test.typed.duration", Duration.ZERO))
                .isEqualTo(Duration.ofSeconds(90));
        assertThat(settingService.getDuration("test.typed.iso-duration", Duration.ZERO))
                .isEqualTo(Duration.ofMinutes(2));
        assertThat(settingService.getString("test.typed.string", "x")).isEqualTo("hello");
    }

    @Test
    void adminCanListUpdateAndDeleteASettingWithAudit() throws Exception {
        String admin = adminToken();

        MvcResult listed = mockMvc.perform(get("/api/v1/admin/settings")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(10))
                .andReturn();
        JsonNode settings = objectMapper.readTree(listed.getResponse().getContentAsString()).path("data");
        assertThat(find(settings, INT_KEY).path("value").asText()).isEqualTo("600");
        assertThat(find(settings, INT_KEY).path("type").asText()).isEqualTo("int");

        int updatesBefore = auditCount("APP_SETTING_UPDATE", "key=" + INT_KEY);
        mockMvc.perform(put("/api/v1/admin/settings/" + INT_KEY)
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("value", "120"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.key").value(INT_KEY))
                .andExpect(jsonPath("$.data.value").value("120"))
                .andExpect(jsonPath("$.data.updatedBy").value("ADMIN"));

        assertThat(settingService.getInt(INT_KEY, 600)).isEqualTo(120);
        assertThat(auditCount("APP_SETTING_UPDATE", "key=" + INT_KEY)).isEqualTo(updatesBefore + 1);

        // The stored type is enforced.
        mockMvc.perform(put("/api/v1/admin/settings/" + INT_KEY)
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("value", "abc"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        int deletesBefore = auditCount("APP_SETTING_DELETE", "key=" + INT_KEY);
        mockMvc.perform(delete("/api/v1/admin/settings/" + INT_KEY)
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(true));

        // The row is gone, so the configured default applies again.
        assertThat(settingService.getInt(INT_KEY, 600)).isEqualTo(600);
        assertThat(auditCount("APP_SETTING_DELETE", "key=" + INT_KEY)).isEqualTo(deletesBefore + 1);

        mockMvc.perform(delete("/api/v1/admin/settings/does.not.exist")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void adminSettingsEndpointsRequireAdminScope() throws Exception {
        mockMvc.perform(get("/api/v1/admin/settings"))
                .andExpect(status().isUnauthorized());

        String user = userToken();
        mockMvc.perform(get("/api/v1/admin/settings")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/admin/settings/" + INT_KEY)
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("value", "1"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/admin/settings/" + INT_KEY)
                        .header("Authorization", bearer(user)))
                .andExpect(status().isForbidden());
    }

    private void resetSettings() {
        controlJdbcTemplate.execute("DROP TABLE IF EXISTS APP_SETTING");
        try (Connection connection = controlDataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection,
                    new EncodedResource(new ClassPathResource("db/control/V7__app_setting.sql"),
                            StandardCharsets.UTF_8));
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        settingService.invalidate();
    }

    private void insert(String key, String value, String type) {
        controlJdbcTemplate.update(
                "INSERT INTO APP_SETTING (SETTING_KEY, SETTING_VALUE, VALUE_TYPE) VALUES (?,?,?)",
                key, value, type);
    }

    private JsonNode find(JsonNode settings, String key) {
        for (JsonNode setting : settings) {
            if (key.equals(setting.path("key").asText())) {
                return setting;
            }
        }
        throw new AssertionError("Setting not found: " + key);
    }

    private int auditCount(String eventType, String detailFragment) {
        Integer count = controlJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM AUDIT_LOG WHERE EVENT_TYPE = ? AND DETAIL LIKE ?",
                Integer.class, eventType, "%" + detailFragment + "%");
        return count == null ? 0 : count;
    }

    private String adminToken() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("serverId", "US400CND", "username", "ADMIN", "password", "123"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String userToken() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("serverId", "US400CND", "username", "ADMIN", "password", "123"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
