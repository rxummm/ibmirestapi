package com.example.ibmirestapi.service;

import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.module.orders.Order;
import com.example.ibmirestapi.module.orders.OrdersMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Excel (xlsx) export/import for the orders module, using Apache POI.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrdersExcelService {

    public static final int DEFAULT_MAX_IMPORT_ROWS = 5000;
    public static final int DEFAULT_MAX_EXPORT_ROWS = 10000;

    private static final String[] HEADERS = {"ORDER_ID", "CUSTOMER_ID", "STATUS", "AMOUNT", "CREATED_AT"};
    private static final String COL_ORDER_ID = "ORDER_ID";
    private static final String COL_CUSTOMER_ID = "CUSTOMER_ID";
    private static final String COL_STATUS = "STATUS";
    private static final String COL_AMOUNT = "AMOUNT";
    private static final String COL_CREATED_AT = "CREATED_AT";
    private static final List<String> REQUIRED_COLUMNS =
            List.of(COL_ORDER_ID, COL_CUSTOMER_ID, COL_STATUS, COL_AMOUNT);
    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE_TIME,
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd"));

    private static final DataFormatter DATA_FORMATTER = new DataFormatter();

    private final OrdersMapper ordersMapper;

    public ExportResult export(List<Order> orders) {
        return export(orders, DEFAULT_MAX_EXPORT_ROWS);
    }

    public ExportResult export(List<Order> orders, int maxRows) {
        int limit = Math.max(maxRows, 0);
        boolean truncated = orders.size() > limit;
        List<Order> rows = truncated ? orders.subList(0, limit) : orders;

        try (Workbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("orders");
            Row header = sheet.createRow(0);
            for (int i = 0; i < HEADERS.length; i++) {
                header.createCell(i).setCellValue(HEADERS[i]);
            }

            int rowIndex = 1;
            for (Order order : rows) {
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
            return new ExportResult(out.toByteArray(), truncated, rows.size());
        } catch (IOException e) {
            throw new ApiException(ErrorCode.IBM_I_ERROR, "Excel export failed", e);
        }
    }

    public Map<String, Object> importOrders(InputStream inputStream) {
        return importOrders(inputStream, DEFAULT_MAX_IMPORT_ROWS);
    }

    /**
     * Import template: the same header as the export plus one example row.
     */
    public byte[] template() {
        try (Workbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("orders");
            Row header = sheet.createRow(0);
            for (int i = 0; i < HEADERS.length; i++) {
                header.createCell(i).setCellValue(HEADERS[i]);
            }
            Row sample = sheet.createRow(1);
            sample.createCell(0).setCellValue(1001);
            sample.createCell(1).setCellValue(501);
            sample.createCell(2).setCellValue("OPEN");
            sample.createCell(3).setCellValue(120.50);
            sample.createCell(4).setCellValue("2024-01-02T03:04:05");

            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new ApiException(ErrorCode.IBM_I_ERROR, "Excel template generation failed", e);
        }
    }

    /**
     * Imports rows from the first sheet. Bad rows are skipped and reported in
     * {@code errors} (row number + reason); successful rows are still inserted.
     */
    public Map<String, Object> importOrders(InputStream inputStream, int maxRows) {
        List<ParsedRow> parsed = new ArrayList<>();
        List<Map<String, Object>> errors = new ArrayList<>();
        int total = 0;
        int limit = Math.max(maxRows, 0);

        try (Workbook workbook = new XSSFWorkbook(inputStream)) {
            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null || sheet.getLastRowNum() < 1) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, "Excel file has no data rows");
            }
            Map<String, Integer> columns = headerColumns(sheet.getRow(0));
            for (String required : REQUIRED_COLUMNS) {
                if (!columns.containsKey(required)) {
                    throw new ApiException(ErrorCode.INVALID_REQUEST,
                            "Missing required column: " + required);
                }
            }

            int dataRows = 0;
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (!isBlank(row)) {
                    dataRows++;
                }
            }
            if (dataRows > limit) {
                throw new ApiException(ErrorCode.INVALID_REQUEST,
                        "Excel file has " + dataRows + " rows; maximum is " + limit);
            }

            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (isBlank(row)) {
                    continue;
                }
                total++;
                int rowNumber = i + 1;
                Map<String, Object> values = rowValues(row, columns);
                try {
                    parsed.add(new ParsedRow(rowNumber, parseRow(row, columns), values));
                } catch (RuntimeException e) {
                    errors.add(error(rowNumber, e.getMessage(), values));
                }
            }
        } catch (IOException e) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Invalid Excel file: " + e.getMessage(), e);
        } catch (ApiException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Invalid Excel file: " + e.getMessage(), e);
        }

        int imported = 0;
        for (ParsedRow row : parsed) {
            try {
                ordersMapper.insert(row.order);
                imported++;
            } catch (RuntimeException e) {
                errors.add(error(row.rowNumber, "Insert failed: " + rootMessage(e), row.values));
            }
        }
        int failed = total - imported;
        log.info("audit orders-import imported={} failed={}", imported, failed);

        errors.sort(Comparator.comparingInt(error -> (Integer) error.get("row")));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", total);
        result.put("imported", imported);
        result.put("failed", failed);
        result.put("errors", errors);
        return result;
    }

    private Order parseRow(Row row, Map<String, Integer> columns) {
        Order order = new Order();
        order.setOrderId(positiveInt(cell(row, columns, COL_ORDER_ID), COL_ORDER_ID));
        order.setCustomerId(positiveInt(cell(row, columns, COL_CUSTOMER_ID), COL_CUSTOMER_ID));

        String status = text(cell(row, columns, COL_STATUS)).toUpperCase(Locale.ROOT);
        if (!Order.VALID_STATUSES.contains(status)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST,
                    COL_STATUS + " must be one of " + Order.VALID_STATUSES);
        }
        order.setStatus(status);

        BigDecimal amount = decimal(cell(row, columns, COL_AMOUNT), COL_AMOUNT);
        if (amount.signum() < 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, COL_AMOUNT + " must be >= 0");
        }
        order.setAmount(amount);

        LocalDateTime createdAt = dateTime(cell(row, columns, COL_CREATED_AT));
        order.setCreatedAt(createdAt == null ? LocalDateTime.now() : createdAt);
        return order;
    }

    private Map<String, Integer> headerColumns(Row header) {
        if (header == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Excel file has no header row");
        }
        Map<String, Integer> columns = new LinkedHashMap<>();
        for (int i = 0; i < header.getLastCellNum(); i++) {
            String name = text(header.getCell(i)).toUpperCase(Locale.ROOT);
            if (StringUtils.hasText(name)) {
                columns.putIfAbsent(name, i);
            }
        }
        return columns;
    }

    private Cell cell(Row row, Map<String, Integer> columns, String column) {
        Integer index = columns.get(column);
        return index == null ? null : row.getCell(index);
    }

    private Integer positiveInt(Cell cell, String field) {
        BigDecimal value = decimal(cell, field);
        int result;
        try {
            result = value.intValueExact();
        } catch (ArithmeticException e) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, field + " must be an integer");
        }
        if (result <= 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, field + " must be > 0");
        }
        return result;
    }

    private BigDecimal decimal(Cell cell, String field) {
        String value = text(cell);
        if (!StringUtils.hasText(value)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, field + " is required");
        }
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, field + " is not a number: " + value);
        }
    }

    private LocalDateTime dateTime(Cell cell) {
        if (cell == null) {
            return null;
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            return DateUtil.getLocalDateTime(cell.getNumericCellValue());
        }
        String value = text(cell);
        if (!StringUtils.hasText(value)) {
            return null;
        }
        for (DateTimeFormatter format : DATE_FORMATS) {
            try {
                return LocalDateTime.parse(value, format);
            } catch (DateTimeParseException ignored) {
                // try the next format
            }
        }
        throw new ApiException(ErrorCode.INVALID_REQUEST, COL_CREATED_AT + " is invalid: " + value);
    }

    private String text(Cell cell) {
        if (cell == null) {
            return "";
        }
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getLocalDateTimeCellValue().toString();
        }
        return DATA_FORMATTER.formatCellValue(cell).trim();
    }

    private boolean isBlank(Row row) {
        if (row == null) {
            return true;
        }
        for (int i = 0; i < row.getLastCellNum(); i++) {
            if (StringUtils.hasText(text(row.getCell(i)))) {
                return false;
            }
        }
        return true;
    }

    private Map<String, Object> error(int rowNumber, String reason, Map<String, Object> values) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("row", rowNumber);
        error.put("reason", reason == null ? "Unknown error" : reason);
        error.put("values", values == null ? new LinkedHashMap<>() : values);
        return error;
    }

    /** Raw cell text of the row, keyed by the template header names. */
    private Map<String, Object> rowValues(Row row, Map<String, Integer> columns) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (String header : HEADERS) {
            if (columns.containsKey(header)) {
                values.put(header, text(cell(row, columns, header)));
            }
        }
        return values;
    }

    private String rootMessage(Throwable throwable) {
        Throwable root = throwable;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        String message = root.getMessage();
        if (message == null) {
            return root.getClass().getSimpleName();
        }
        return message.length() > 200 ? message.substring(0, 200) : message;
    }

    private static final class ParsedRow {
        private final int rowNumber;
        private final Order order;
        private final Map<String, Object> values;

        private ParsedRow(int rowNumber, Order order, Map<String, Object> values) {
            this.rowNumber = rowNumber;
            this.order = order;
            this.values = values;
        }
    }

    public static final class ExportResult {
        private final byte[] data;
        private final boolean truncated;
        private final int rows;

        public ExportResult(byte[] data, boolean truncated, int rows) {
            this.data = data;
            this.truncated = truncated;
            this.rows = rows;
        }

        public byte[] getData() {
            return data;
        }

        public boolean isTruncated() {
            return truncated;
        }

        public int getRows() {
            return rows;
        }
    }
}
