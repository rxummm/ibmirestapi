package com.example.ibmirestapi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Order history, attachments and the import template. Mutates mock data, so
 * the context is discarded afterwards.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class OrderHistoryAttachmentIntegrationTest {

    private static final String XLSX =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void updateWritesOneHistoryRowPerChangedField() throws Exception {
        String token = login("ADMIN", "123");

        mockMvc.perform(put("/api/v1/servers/US400CND/orders/1001")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "CLOSED", "amount", "130.00"))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/servers/US400CND/orders/1001/history")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[*].fieldName",
                        containsInAnyOrder("STATUS", "AMOUNT")))
                .andExpect(jsonPath("$.data[*].changedBy", everyItem(is("ADMIN"))))
                .andExpect(jsonPath("$.data[*].oldValue",
                        containsInAnyOrder("OPEN", "120.50")))
                .andExpect(jsonPath("$.data[*].newValue",
                        containsInAnyOrder("CLOSED", "130.00")));
    }

    @Test
    void unchangedValueWritesNoHistory() throws Exception {
        String token = login("ADMIN", "123");

        mockMvc.perform(put("/api/v1/servers/US400CND/orders/1003")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "CLOSED"))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/servers/US400CND/orders/1003/history")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    void historyOfUnknownOrderIsRejected() throws Exception {
        String token = login("ADMIN", "123");

        mockMvc.perform(get("/api/v1/servers/US400CND/orders/999999/history")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void attachmentLifecycle() throws Exception {
        String token = login("ADMIN", "123");
        byte[] bytes = "hello attachment".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "hello.txt", "text/plain", bytes);

        MvcResult uploaded = mockMvc.perform(multipart("/api/v1/servers/US400CND/orders/1004/attachments")
                        .file(file)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.filename").value("hello.txt"))
                .andExpect(jsonPath("$.data.contentType").value("text/plain"))
                .andExpect(jsonPath("$.data.fileSize").value(bytes.length))
                .andExpect(jsonPath("$.data.uploadedBy").value("ADMIN"))
                .andExpect(jsonPath("$.data.content").doesNotExist())
                .andReturn();
        String attachmentId = objectMapper.readTree(uploaded.getResponse().getContentAsString())
                .get("data").get("id").asText();

        mockMvc.perform(get("/api/v1/servers/US400CND/orders/1004/attachments")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].id").value(attachmentId));

        mockMvc.perform(get("/api/v1/servers/US400CND/orders/1004/attachments/" + attachmentId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(content().bytes(bytes))
                .andExpect(header().string("Content-Type", containsString("text/plain")))
                .andExpect(header().string("Content-Disposition", containsString("hello.txt")));

        mockMvc.perform(delete("/api/v1/servers/US400CND/orders/1004/attachments/" + attachmentId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(1));

        mockMvc.perform(get("/api/v1/servers/US400CND/orders/1004/attachments/" + attachmentId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void attachmentOverOneMegabyteIsRejected() throws Exception {
        String token = login("ADMIN", "123");
        MockMultipartFile big = new MockMultipartFile("file", "big.bin",
                "application/octet-stream", new byte[1024 * 1024 + 1]);

        mockMvc.perform(multipart("/api/v1/servers/US400CND/orders/1004/attachments")
                        .file(big)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void attachmentUploadRequiresWritePermission() throws Exception {
        String readOnly = login("USER1", "user-pass");
        MockMultipartFile file = new MockMultipartFile("file", "a.txt", "text/plain", new byte[]{1});

        mockMvc.perform(multipart("/api/v1/servers/US400CND/orders/1004/attachments")
                        .file(file)
                        .header("Authorization", bearer(readOnly)))
                .andExpect(status().isForbidden());
    }

    @Test
    void importTemplateIsXlsxWithAttachmentHeader() throws Exception {
        String token = login("ADMIN", "123");

        mockMvc.perform(get("/api/v1/servers/US400CND/orders/import-template")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(content().contentType(XLSX))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=orders-import-template.xlsx"));
    }

    private String login(String user, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serverId", "US400CND", "username", user, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
        return node.get("accessToken").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
