package com.example.ibmirestapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.ByteArrayOutputStream;
import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Write validation, optimistic locking and import/export limits for orders.
 * Mutates mock data, so the context is discarded afterwards.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class OrderWriteValidationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void updateRejectsInvalidValues() throws Exception {
        String token = login();

        java.util.List<Map<String, Object>> bodies = java.util.List.of(
                Map.<String, Object>of("status", "CANCELLED"),
                Map.<String, Object>of("status", ""),
                Map.<String, Object>of("amount", -1),
                Map.<String, Object>of("amount", "abc"),
                Map.<String, Object>of("customerId", 0),
                Map.<String, Object>of("customerId", "1.5"),
                Map.<String, Object>of("version", -1));
        for (Map<String, Object> body : bodies) {
            mockMvc.perform(put("/api/v1/servers/US400CND/orders/1004")
                            .header("Authorization", bearer(token))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(body)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
    }

    @Test
    void updateAcceptsValidValues() throws Exception {
        String token = login();

        mockMvc.perform(put("/api/v1/servers/US400CND/orders/1004")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "shipped", "amount", "12.34", "customerId", 777))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SHIPPED"))
                .andExpect(jsonPath("$.data.amount").value(12.34))
                .andExpect(jsonPath("$.data.customerId").value(777))
                .andExpect(jsonPath("$.data.version").value(1));
    }

    @Test
    void staleVersionIsRejected() throws Exception {
        String token = login();
        int version = currentVersion(token, 1003);

        mockMvc.perform(put("/api/v1/servers/US400CND/orders/1003")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "OPEN", "version", version))))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/v1/servers/US400CND/orders/1003")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "CLOSED", "version", version))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK_CONFLICT"));

        mockMvc.perform(get("/api/v1/servers/US400CND/orders?orderId=1003")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].version").value(version + 1));
    }

    @Test
    void importReportsRowErrorsAndKeepsStatistics() throws Exception {
        String token = login();
        byte[] xlsx = xlsx(new Object[][]{
                {"ORDER_ID", "CUSTOMER_ID", "STATUS", "AMOUNT", "CREATED_AT"},
                {9001, 501, "OPEN", 10.5, "2024-01-02T03:04:05"},
                {9002, 502, "NOT_A_STATUS", 10.5, ""}
        });

        mockMvc.perform(multipart("/api/v1/servers/US400CND/orders/import")
                        .file(new MockMultipartFile("file", "orders.xlsx",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsx))
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.imported").value(1))
                .andExpect(jsonPath("$.data.failed").value(1))
                .andExpect(jsonPath("$.data.errors", hasSize(1)))
                .andExpect(jsonPath("$.data.errors[0].row").value(3))
                .andExpect(jsonPath("$.data.errors[0].reason").isNotEmpty());
    }

    @Test
    void exportDoesNotSetTruncationHeaderForSmallResult() throws Exception {
        String token = login();

        mockMvc.perform(get("/api/v1/servers/US400CND/orders/export")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("X-Export-Truncated"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=orders.xlsx"));
    }

    private int currentVersion(String token, int orderId) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/servers/US400CND/orders?orderId=" + orderId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(1)))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("data").get("content").get(0).get("version").asInt();
    }

    private byte[] xlsx(Object[][] rows) throws Exception {
        try (Workbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("orders");
            for (int r = 0; r < rows.length; r++) {
                Row row = sheet.createRow(r);
                for (int c = 0; c < rows[r].length; c++) {
                    Object value = rows[r][c];
                    Cell cell = row.createCell(c);
                    if (value instanceof Number) {
                        cell.setCellValue(((Number) value).doubleValue());
                    } else {
                        cell.setCellValue(String.valueOf(value));
                    }
                }
            }
            workbook.write(out);
            return out.toByteArray();
        }
    }

    private String login() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/user/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "serverId", "US400CND", "username", "ADMIN", "password", "123"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
