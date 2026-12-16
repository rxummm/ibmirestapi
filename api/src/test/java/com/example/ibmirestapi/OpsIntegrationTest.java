package com.example.ibmirestapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for the read-only /ops module. The US400CND mock database
 * emulates the QSYS2 services as tables (see resources/mock/US400CND.sql).
 */
@SpringBootTest
@AutoConfigureMockMvc
class OpsIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void jobsAreFilteredAndPaged() throws Exception {
        String token = adminToken();

        mockMvc.perform(get("/api/v1/servers/US400CND/ops/jobs?page=0&size=2")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(2)))
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(2))
                .andExpect(jsonPath("$.data.totalElements").value(4))
                .andExpect(jsonPath("$.data.content[0].JOB_NUMBER").value("123456"))
                .andExpect(jsonPath("$.data.content[0].USER_NAME").value("QUSER"))
                .andExpect(jsonPath("$.data.content[0].JOB_STATUS").value("ACTIVE"));

        mockMvc.perform(get("/api/v1/servers/US400CND/ops/jobs?page=1&size=2")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].JOB_NUMBER").value("123458"))
                .andExpect(jsonPath("$.data.content[1].JOB_NUMBER").value("123460"));

        mockMvc.perform(get("/api/v1/servers/US400CND/ops/jobs?jobUser=quser&status=msgw")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(1)))
                .andExpect(jsonPath("$.data.content[0].JOB_NUMBER").value("123457"))
                .andExpect(jsonPath("$.data.content[0].JOB_NAME").value("QHTTPSVR"))
                .andExpect(jsonPath("$.data.totalElements").value(1));
    }

    @Test
    void jobDetailIsReturnedOrNotFound() throws Exception {
        String token = adminToken();

        mockMvc.perform(get("/api/v1/servers/US400CND/ops/jobs/123457/QUSER/QHTTPSVR")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.JOB_NUMBER").value("123457"))
                .andExpect(jsonPath("$.data.JOB_STATUS").value("MSGW"))
                .andExpect(jsonPath("$.data.SUBSYSTEM").value("QHTTPSVR"))
                .andExpect(jsonPath("$.data.CURRENT_USER").value("QUSER"))
                .andExpect(jsonPath("$.data.THREAD_COUNT").value(4));

        mockMvc.perform(get("/api/v1/servers/US400CND/ops/jobs/999999/NOBODY/NOPE")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void jobLogIsPaged() throws Exception {
        String token = adminToken();

        mockMvc.perform(get("/api/v1/servers/US400CND/ops/jobs/123456/QUSER/QHTTPSVR/log?page=0&size=2")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(2)))
                .andExpect(jsonPath("$.data.totalElements").value(4))
                .andExpect(jsonPath("$.data.content[0].SEQUENCE").value(1))
                .andExpect(jsonPath("$.data.content[0].MESSAGE_ID").value("CPF1124"));

        mockMvc.perform(get("/api/v1/servers/US400CND/ops/jobs/123456/QUSER/QHTTPSVR/log?page=1&size=2")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].SEQUENCE").value(3))
                .andExpect(jsonPath("$.data.content[0].MESSAGE_ID").value("CPIAD12"));
    }

    @Test
    void messageQueuesAreListed() throws Exception {
        mockMvc.perform(get("/api/v1/servers/US400CND/ops/message-queues")
                        .header("Authorization", bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(3)))
                .andExpect(jsonPath("$.data[0].MESSAGE_QUEUE_NAME").value("QSYSMSG"))
                .andExpect(jsonPath("$.data[1].MESSAGE_QUEUE_NAME").value("QSYSOPR"))
                .andExpect(jsonPath("$.data[1].MESSAGE_QUEUE_LIBRARY").value("QSYS"))
                .andExpect(jsonPath("$.data[1].MESSAGE_COUNT").value(3))
                .andExpect(jsonPath("$.data[2].MESSAGE_QUEUE_NAME").value("QUSER"));
    }

    @Test
    void messagesAreFilteredByQueueAndSeverity() throws Exception {
        String token = adminToken();

        mockMvc.perform(get("/api/v1/servers/US400CND/ops/messages?queue=qsysopr&severity=40&page=0&size=1")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(1)))
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].MESSAGE_ID").value("CPF0912"))
                .andExpect(jsonPath("$.data.content[0].SEVERITY").value(40))
                .andExpect(jsonPath("$.data.content[0].MESSAGE_QUEUE_LIBRARY").value("QSYS"));

        mockMvc.perform(get("/api/v1/servers/US400CND/ops/messages?queue=QSYSOPR&severity=40&page=1&size=1")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].MESSAGE_ID").value("CPF9845"));

        mockMvc.perform(get("/api/v1/servers/US400CND/ops/messages?severity=abc")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void performanceIncludesSystemStatusAndMemoryPools() throws Exception {
        mockMvc.perform(get("/api/v1/servers/US400CND/ops/performance")
                        .header("Authorization", bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.system.CURRENT_SYSTEM_NAME").value("IBMI01"))
                .andExpect(jsonPath("$.data.system.OS_VERSION").value("V7R5M0"))
                .andExpect(jsonPath("$.data.system.CONFIGURED_CPUS").value(4))
                .andExpect(jsonPath("$.data.system.ACTIVE_JOBS_IN_SYSTEM").value(45))
                .andExpect(jsonPath("$.data.memoryPools", hasSize(4)))
                .andExpect(jsonPath("$.data.memoryPools[0].POOL_ID").value("1"))
                .andExpect(jsonPath("$.data.memoryPools[0].POOL_NAME").value("*MACHINE"));
    }

    @Test
    void aspInfoIsListed() throws Exception {
        mockMvc.perform(get("/api/v1/servers/US400CND/ops/storage/asp")
                        .header("Authorization", bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].ASP_NUMBER").value(1))
                .andExpect(jsonPath("$.data[0].ASP_NAME").value("System ASP"))
                .andExpect(jsonPath("$.data[0].ASP_STATE").value("AVAILABLE"))
                .andExpect(jsonPath("$.data[0].DISK_UNITS").value(12))
                .andExpect(jsonPath("$.data[0].MIRRORED").value(true))
                .andExpect(jsonPath("$.data[1].ASP_NUMBER").value(2))
                .andExpect(jsonPath("$.data[1].MIRRORED").value(false));
    }

    @Test
    void tempStorageIsSortedByCurrentUsage() throws Exception {
        mockMvc.perform(get("/api/v1/servers/US400CND/ops/storage/temp-storage")
                        .header("Authorization", bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(3)))
                .andExpect(jsonPath("$.data[0].JOB_NAME").value("QDBSRV01"))
                .andExpect(jsonPath("$.data[0].JOB_NUMBER").value("123459"))
                .andExpect(jsonPath("$.data[1].JOB_NAME").value("QHTTPSVR"))
                .andExpect(jsonPath("$.data[2].JOB_NAME").value("APIJOB"));
    }

    @Test
    void usersAreListed() throws Exception {
        mockMvc.perform(get("/api/v1/servers/US400CND/ops/users")
                        .header("Authorization", bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(5)))
                .andExpect(jsonPath("$.data[0].AUTHORIZATION_NAME").value("APIUSER"))
                .andExpect(jsonPath("$.data[0].STATUS").value("*ENABLED"))
                .andExpect(jsonPath("$.data[0].USER_CLASS_NAME").value("*PGMR"))
                .andExpect(jsonPath("$.data[4].AUTHORIZATION_NAME").value("TESTUSER"))
                .andExpect(jsonPath("$.data[4].STATUS").value("*DISABLED"));
    }

    @Test
    void subsystemsAreListed() throws Exception {
        mockMvc.perform(get("/api/v1/servers/US400CND/ops/subsystems")
                        .header("Authorization", bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(5)))
                .andExpect(jsonPath("$.data[0].SUBSYSTEM_NAME").value("QBATCH"))
                .andExpect(jsonPath("$.data[0].SUBSYSTEM_STATUS").value("ACTIVE"))
                .andExpect(jsonPath("$.data[0].ACTIVE_JOBS").value(4));
    }

    @Test
    void jobQueuesAreListed() throws Exception {
        mockMvc.perform(get("/api/v1/servers/US400CND/ops/job-queues")
                        .header("Authorization", bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(4)))
                .andExpect(jsonPath("$.data[0].JOB_QUEUE_NAME").value("QBATCH"))
                .andExpect(jsonPath("$.data[0].JOB_QUEUE_LIBRARY").value("QGPL"))
                .andExpect(jsonPath("$.data[0].NUMBER_OF_JOBS").value(2))
                .andExpect(jsonPath("$.data[3].JOB_QUEUE_NAME").value("QSYSNOMAX"))
                .andExpect(jsonPath("$.data[3].MAXIMUM_ACTIVE_JOBS").value(-1));
    }

    @Test
    void sizeIsCappedAtOneHundred() throws Exception {
        mockMvc.perform(get("/api/v1/servers/US400CND/ops/jobs?page=0&size=500")
                        .header("Authorization", bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.size").value(100))
                .andExpect(jsonPath("$.data.totalElements").value(4));
    }

    @Test
    void opsRequiresAdminScopeAndOpsCapability() throws Exception {
        mockMvc.perform(get("/api/v1/servers/US400CND/ops/jobs"))
                .andExpect(status().isUnauthorized());

        String readToken = clientToken("ai-agent", "change-me-ai", "ibmi.read");
        mockMvc.perform(get("/api/v1/servers/US400CND/ops/jobs")
                        .header("Authorization", bearer(readToken)))
                .andExpect(status().isForbidden());

        // 演示配置下四台服务器都启用 ops：管理员可以访问 US400HKD。
        // 能力缺失的负向用例见 ApiIntegrationTest.modulesAreServerSpecific。
        mockMvc.perform(get("/api/v1/servers/US400HKD/ops/jobs")
                        .header("Authorization", bearer(adminToken())))
                .andExpect(status().isOk());
    }

    private String adminToken() throws Exception {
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

    private String clientToken(String clientId, String secret, String scope) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "client_credentials")
                        .param("client_id", clientId)
                        .param("client_secret", secret)
                        .param("scope", scope))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("access_token").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
