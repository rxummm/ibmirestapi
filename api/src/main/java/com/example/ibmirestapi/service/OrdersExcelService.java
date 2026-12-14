package com.example.ibmirestapi.service;

import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.module.orders.Order;
import com.example.ibmirestapi.module.orders.OrdersMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Excel (xlsx) export/import for the orders module, using Apache POI.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrdersExcelService {

    private static final String[] HEADERS = {"ORDER_ID", "CUSTOMER_ID", "STATUS", "AMOUNT", "CREATED_AT"};

    private final OrdersMapper ordersMapper;

    public byte[] export(List<Order> orders) {
        try (Workbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("orders");
            Row header = sheet.createRow(0);
            for (int i = 0; i < HEADERS.length; i++) {
                header.createCell(i).setCellValue(HEADERS[i]);
            }

            int rowIndex = 1;
            for (Order order : orders) {
                Row row = sheet.createRow(rowIndex++);
                row.createCell(0).setCellValue(order.getOrderId() == null ? 0 : order.getOrderId());
                row.createCell(1).setCellValue(order.getCustomerId() == null ? 0 : order.getCustomerId());
                row.createCell(2).setCellValue(order.getStatus() == null ? "" : order.getStatus());
                row.createCell(3).setCellValue(
                        order.getAmount() == null ? 0 : order.getAmount().doubleValue());
                row.createCell(4).setCellValue(
                        order.getCreatedAt() == null ? "" : order.getCreatedAt().toString());
            }

            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new ApiException(ErrorCode.IBM_I_ERROR, "Excel export failed", e);
        }
    }

    public Map<String, Object> importOrders(InputStream inputStream) {
        List<Order> orders;
        try (Workbook workbook = new XSSFWorkbook(inputStream)) {
            Sheet sheet = workbook.getSheetAt(0);
            orders = new ArrayList<>();
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row == null) {
                    continue;
                }
                Order order = new Order();
                order.setOrderId((int) numeric(row.getCell(0)));
                order.setCustomerId((int) numeric(row.getCell(1)));
                order.setStatus(text(row.getCell(2)));
                order.setAmount(BigDecimal.valueOf(numeric(row.getCell(3))));
                order.setCreatedAt(LocalDateTime.now());
                orders.add(order);
            }
        } catch (IOException | RuntimeException e) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Invalid Excel file: " + e.getMessage(), e);
        }

        int imported = 0;
        int failed = 0;
        for (Order order : orders) {
            try {
                ordersMapper.insert(order);
                imported++;
            } catch (RuntimeException e) {
                failed++;
            }
        }
        log.info("audit orders-import imported={} failed={}", imported, failed);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", orders.size());
        result.put("imported", imported);
        result.put("failed", failed);
        return result;
    }

    private double numeric(Cell cell) {
        if (cell == null) {
            return 0;
        }
        if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
            return cell.getNumericCellValue();
        }
        String value = cell.getStringCellValue();
        return value == null || value.isBlank() ? 0 : Double.parseDouble(value.trim());
    }

    private String text(Cell cell) {
        return cell == null ? "" : cell.getStringCellValue();
    }
}
