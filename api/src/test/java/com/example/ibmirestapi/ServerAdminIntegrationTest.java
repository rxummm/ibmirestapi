package com.example.ibmirestapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Server registry CRUD against the control database. Rows are removed after
 * every test and the context is discarded afterwards because the registry is
 * read at startup by the next context.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ServerAdminIntegrationTest {

    private static final String PREFIX = "ITSRV";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate controlJdbcTemplate;

    @AfterEach
    void cleanUp() {
        controlJdbcTemplate.update("DELETE FROM IBMI_SERVER_CAPABILITY WHERE SERVER_ID LIKE ?", PREFIX + "%");
        controlJdbcTemplate.update("DELETE FROM IBMI_SERVER_TABLE WHERE SERVER_ID LIKE ?", PREFIX + "%");
        controlJdbcTemplate.update("DELETE FROM IBMI_SERVER WHERE SERVER_ID LIKE ?", PREFIX + "%");
    }

    @Test
    void serverCanBeCreatedUpdatedAndDeleted() throws Exception {
        String admin = adminToken();
        String serverId = newServerId();
        String createBody = json(Map.of(
                "serverId", serverId,
                "description", "integration server",
                "mock", true,
                "jdbcUrl", "jdbc:h2:mem:" + serverId + ";MODE=DB2;DB_CLOSE_DELAY=-1",
                "capabilities", List.of("core", "orders"),
                "allowedTables", List.of("ORDERLIB.ORDERS"),
                "poolSize", 2));

        mockMvc.perform(post("/api/v1/admin/servers")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.serverId").value(serverId))
                .andExpect(jsonPath("$.data.restartRequired").value(true));

        assertThat(count("SELECT COUNT(*) FROM IBMI_SERVER WHERE SERVER_ID = ?", serverId)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM IBMI_SERVER_CAPABILITY WHERE SERVER_ID = ?", serverId)).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM IBMI_SERVER_TABLE WHERE SERVER_ID = ?", serverId)).isEqualTo(1);

        // Duplicate server id.
        mockMvc.perform(post("/api/v1/admin/servers")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/v1/admin/servers/" + serverId)
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "description", "updated",
                                "poolSize", 4,
                                "capabilities", List.of("core")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.description").value("updated"))
                .andExpect(jsonPath("$.data.poolSize").value(4))
                .andExpect(jsonPath("$.data.capabilities.length()").value(1))
                .andExpect(jsonPath("$.data.restartRequired").value(true));
        assertThat(count("SELECT COUNT(*) FROM IBMI_SERVER_CAPABILITY WHERE SERVER_ID = ?", serverId)).isEqualTo(1);

        mockMvc.perform(delete("/api/v1/admin/servers/" + serverId)
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.serverId").value(serverId))
                .andExpect(jsonPath("$.data.restartRequired").value(true));

        assertThat(count("SELECT COUNT(*) FROM IBMI_SERVER WHERE SERVER_ID = ?", serverId)).isZero();
    }

    @Test
    void invalidServerWritesAreRejected() throws Exception {
        String admin = adminToken();
        String serverId = newServerId();

        // Real server without host or jdbcUrl.
        mockMvc.perform(post("/api/v1/admin/servers")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("serverId", serverId, "mock", false,
                                "capabilities", List.of("core")))))
                .andExpect(status().isBadRequest());

        // Mock server needs a jdbcUrl.
        mockMvc.perform(post("/api/v1/admin/servers")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("serverId", serverId, "mock", true, "host", "h2"))))
                .andExpect(status().isBadRequest());

        // Allowed table must be LIB.TABLE.
        mockMvc.perform(post("/api/v1/admin/servers")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("serverId", serverId, "mock", true,
                                "jdbcUrl", "jdbc:h2:mem:ITSRV;MODE=DB2",
                                "allowedTables", List.of("ORDERS")))))
                .andExpect(status().isBadRequest());

        // Unknown server on update/delete.
        mockMvc.perform(patch("/api/v1/admin/servers/NO_SUCH_SERVER")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\":\"x\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/admin/servers/NO_SUCH_SERVER")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isNotFound());
    }

    @Test
    void serverAdminRequiresAdminScope() throws Exception {
        mockMvc.perform(get("/api/v1/admin/servers"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/admin/servers")
                        .header("Authorization", bearer(userToken())))
                .andExpect(status().isForbidden());
    }

    private String newServerId() {
        return PREFIX + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    private int count(String sql, Object... args) {
        Integer count = controlJdbcTemplate.queryForObject(sql, Integer.class, args);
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
