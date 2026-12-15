package com.example.ibmirestapi;

import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.module.orders.Order;
import com.example.ibmirestapi.module.orders.OrdersMapper;
import com.example.ibmirestapi.service.OrdersExcelService;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Plain unit tests for Excel import/export limits and per-row error handling.
 */
@ExtendWith(MockitoExtension.class)
class OrdersExcelServiceTest {

    @Mock
    private OrdersMapper ordersMapper;

    @Test
    void importReportsRowErrorsAndPreservesCreatedAt() throws Exception {
        when(ordersMapper.insert(any(Order.class))).thenReturn(1);
        OrdersExcelService service = new OrdersExcelService(ordersMapper);

        byte[] xlsx = xlsx(new Object[][]{
                {"ORDER_ID", "CUSTOMER_ID", "STATUS", "AMOUNT", "CREATED_AT"},
                {9001, 501, "OPEN", 10.5, "2024-01-02T03:04:05"},
                {9002, 0, "OPEN", 10.5, ""},
                {9003, 501, "BAD", 10.5, ""},
                {9004, 501, "OPEN", -1, ""}
        });

        Map<String, Object> result = service.importOrders(new ByteArrayInputStream(xlsx));

        assertThat(result.get("total")).isEqualTo(4);
        assertThat(result.get("imported")).isEqualTo(1);
        assertThat(result.get("failed")).isEqualTo(3);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> errors = (List<Map<String, Object>>) result.get("errors");
        assertThat(errors).hasSize(3);
        assertThat(errors).extracting(error -> error.get("row")).containsExactly(3, 4, 5);
        assertThat(errors).allSatisfy(error -> assertThat(error.get("reason")).isNotNull());

        ArgumentCaptor<Order> captor = ArgumentCaptor.forClass(Order.class);
        verify(ordersMapper).insert(captor.capture());
        assertThat(captor.getValue().getCreatedAt()).isEqualTo(LocalDateTime.of(2024, 1, 2, 3, 4, 5));
    }

    @Test
    void importRejectsFilesOverRowLimit() throws Exception {
        OrdersExcelService service = new OrdersExcelService(ordersMapper);

        byte[] xlsx = xlsx(new Object[][]{
                {"ORDER_ID", "CUSTOMER_ID", "STATUS", "AMOUNT"},
                {9001, 501, "OPEN", 10.5},
                {9002, 501, "OPEN", 10.5},
                {9003, 501, "OPEN", 10.5}
        });

        assertThatThrownBy(() -> service.importOrders(new ByteArrayInputStream(xlsx), 2))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("maximum is 2");
    }

    @Test
    void importRejectsMissingRequiredColumn() throws Exception {
        OrdersExcelService service = new OrdersExcelService(ordersMapper);

        byte[] xlsx = xlsx(new Object[][]{
                {"ORDER_ID", "CUSTOMER_ID", "AMOUNT"},
                {9001, 501, 10.5}
        });

        assertThatThrownBy(() -> service.importOrders(new ByteArrayInputStream(xlsx)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("STATUS");
    }

    @Test
    void exportTruncatesAtLimit() throws Exception {
        OrdersExcelService service = new OrdersExcelService(ordersMapper);
        List<Order> orders = List.of(order(1001), order(1002), order(1003));

        OrdersExcelService.ExportResult full = service.export(orders, 10);
        assertThat(full.isTruncated()).isFalse();
        assertThat(full.getRows()).isEqualTo(3);
        assertThat(rowsIn(full.getData())).isEqualTo(3);

        OrdersExcelService.ExportResult limited = service.export(orders, 2);
        assertThat(limited.isTruncated()).isTrue();
        assertThat(limited.getRows()).isEqualTo(2);
        assertThat(rowsIn(limited.getData())).isEqualTo(2);
    }

    @Test
    void importErrorIncludesRawRowValues() throws Exception {
        OrdersExcelService service = new OrdersExcelService(ordersMapper);

        byte[] xlsx = xlsx(new Object[][]{
                {"ORDER_ID", "CUSTOMER_ID", "STATUS", "AMOUNT", "CREATED_AT"},
                {9002, 0, "OPEN", 10.5, ""}
        });

        Map<String, Object> result = service.importOrders(new ByteArrayInputStream(xlsx));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> errors = (List<Map<String, Object>>) result.get("errors");
        assertThat(errors).hasSize(1);
        @SuppressWarnings("unchecked")
        Map<String, Object> values = (Map<String, Object>) errors.get(0).get("values");
        assertThat(values)
                .containsEntry("ORDER_ID", "9002")
                .containsEntry("CUSTOMER_ID", "0")
                .containsEntry("STATUS", "OPEN")
                .containsEntry("AMOUNT", "10.5")
                .containsEntry("CREATED_AT", "");
    }

    @Test
    void templateHasExportHeaderAndSampleRow() throws Exception {
        OrdersExcelService service = new OrdersExcelService(ordersMapper);

        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(service.template()))) {
            Sheet sheet = workbook.getSheetAt(0);
            Row header = sheet.getRow(0);
            assertThat(header.getCell(0).getStringCellValue()).isEqualTo("ORDER_ID");
            assertThat(header.getCell(1).getStringCellValue()).isEqualTo("CUSTOMER_ID");
            assertThat(header.getCell(2).getStringCellValue()).isEqualTo("STATUS");
            assertThat(header.getCell(3).getStringCellValue()).isEqualTo("AMOUNT");
            assertThat(header.getCell(4).getStringCellValue()).isEqualTo("CREATED_AT");

            Row sample = sheet.getRow(1);
            assertThat(sample.getCell(0).getNumericCellValue()).isEqualTo(1001d);
            assertThat(sample.getCell(2).getStringCellValue()).isEqualTo("OPEN");
        }
    }

    private int rowsIn(byte[] xlsx) throws Exception {
        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            Sheet sheet = workbook.getSheetAt(0);
            // Physical rows minus the header row.
            return sheet.getPhysicalNumberOfRows() - 1;
        }
    }

    private Order order(int id) {
        Order order = new Order();
        order.setOrderId(id);
        order.setCustomerId(501);
        order.setStatus("OPEN");
        order.setAmount(BigDecimal.TEN);
        order.setCreatedAt(LocalDateTime.now());
        return order;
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
}
