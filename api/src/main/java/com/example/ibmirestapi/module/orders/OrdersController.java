package com.example.ibmirestapi.module.orders;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.example.ibmirestapi.capability.RequiresCapability;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.service.OrdersExcelService;
import com.example.ibmirestapi.web.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Orders module. Only available on IBM i servers that declare the
 * "orders" capability (for example US400CND).
 */
@RestController
@RequestMapping("/api/v1/servers/{serverId}")
@RequiredArgsConstructor
@RequiresCapability("orders")
public class OrdersController {

    private final OrdersMapper ordersMapper;
    private final OrdersExcelService ordersExcelService;

    @GetMapping("/orders")
    @PreAuthorize("@perm.can('orders.list')")
    public ApiResponse<Map<String, Object>> list(
            @PathVariable String serverId,
            @RequestParam(defaultValue = "0") long page,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer customerId,
            @RequestParam(required = false) Integer orderId,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount) {

        long safePage = Math.max(page, 0);
        long safeSize = Math.min(Math.max(size, 1), 100);
        long offset = safePage * safeSize;

        long total = ordersMapper.selectCount(filter(status, customerId, orderId, minAmount, maxAmount));
        List<Order> records = ordersMapper.selectList(
                filter(status, customerId, orderId, minAmount, maxAmount)
                        .orderByAsc("ORDER_ID")
                        .last("OFFSET " + offset + " ROWS FETCH NEXT " + safeSize + " ROWS ONLY"));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("content", records);
        result.put("page", safePage);
        result.put("size", safeSize);
        result.put("totalElements", total);
        return ApiResponse.ok(result);
    }

    @GetMapping("/orders/cursor")
    @PreAuthorize("@perm.can('orders.list')")
    public ApiResponse<Map<String, Object>> cursor(
            @PathVariable String serverId,
            @RequestParam(required = false) Integer afterOrderId,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer customerId,
            @RequestParam(required = false) Integer orderId,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount) {

        long safeSize = Math.min(Math.max(size, 1), 100);
        QueryWrapper<Order> wrapper = filter(status, customerId, orderId, minAmount, maxAmount);
        if (afterOrderId != null) {
            wrapper.gt("ORDER_ID", afterOrderId);
        }
        wrapper.orderByAsc("ORDER_ID").last("FETCH NEXT " + (safeSize + 1) + " ROWS ONLY");

        List<Order> rows = ordersMapper.selectList(wrapper);
        boolean hasMore = rows.size() > safeSize;
        if (hasMore) {
            rows = rows.subList(0, (int) safeSize);
        }
        Integer nextCursor = rows.isEmpty() ? null : rows.get(rows.size() - 1).getOrderId();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("content", rows);
        result.put("size", safeSize);
        result.put("hasMore", hasMore);
        result.put("nextCursor", nextCursor);
        return ApiResponse.ok(result);
    }

    @DeleteMapping("/orders/{orderId}")
    @PreAuthorize("@perm.can('orders.delete')")
    public ApiResponse<Map<String, Object>> delete(@PathVariable String serverId, @PathVariable Integer orderId) {
        int deleted = ordersMapper.deleteById(orderId);
        if (deleted == 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Order not found: " + orderId);
        }
        return ApiResponse.ok(Map.of("deleted", deleted));
    }

    @PutMapping("/orders/{orderId}")
    @PreAuthorize("@perm.can('orders.edit')")
    public ApiResponse<Order> update(@PathVariable String serverId,
                                     @PathVariable Integer orderId,
                                     @RequestBody Map<String, Object> body) {
        Order order = ordersMapper.selectById(orderId);
        if (order == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Order not found: " + orderId);
        }
        if (body.containsKey("status")) {
            String status = body.get("status") == null
                    ? "" : String.valueOf(body.get("status")).trim().toUpperCase(Locale.ROOT);
            if (!Order.VALID_STATUSES.contains(status)) {
                throw new ApiException(ErrorCode.INVALID_REQUEST,
                        "status must be one of " + Order.VALID_STATUSES);
            }
            order.setStatus(status);
        }
        if (body.containsKey("amount")) {
            BigDecimal amount = decimal(body.get("amount"), "amount");
            if (amount.signum() < 0) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, "amount must be >= 0");
            }
            order.setAmount(amount);
        }
        if (body.containsKey("customerId")) {
            Integer customerId = integer(body.get("customerId"), "customerId");
            if (customerId <= 0) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, "customerId must be > 0");
            }
            order.setCustomerId(customerId);
        }
        if (body.containsKey("version")) {
            Integer version = integer(body.get("version"), "version");
            if (version < 0) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, "version must be >= 0");
            }
            order.setVersion(version);
        }

        int updated = ordersMapper.updateById(order);
        if (updated == 0) {
            throw new ApiException(ErrorCode.OPTIMISTIC_LOCK_CONFLICT,
                    "Order " + orderId + " was modified by another request; reload and retry");
        }
        return ApiResponse.ok(order);
    }

    @PostMapping("/orders/batch-delete")
    @PreAuthorize("@perm.can('orders.delete')")
    public ApiResponse<Map<String, Object>> batchDelete(@PathVariable String serverId,
                                                        @RequestBody Map<String, List<Integer>> body) {
        List<Integer> ids = body.getOrDefault("ids", List.of());
        if (ids.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "ids is required");
        }
        int deleted = ordersMapper.deleteBatchIds(ids);
        return ApiResponse.ok(Map.of("deleted", deleted));
    }

    @GetMapping("/orders/export")
    @PreAuthorize("@perm.can('orders.export')")
    public ResponseEntity<byte[]> export(
            @PathVariable String serverId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer customerId,
            @RequestParam(required = false) Integer orderId,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount) {
        List<Order> orders = ordersMapper.selectList(
                filter(status, customerId, orderId, minAmount, maxAmount)
                        .orderByAsc("ORDER_ID")
                        .last("FETCH NEXT " + (OrdersExcelService.DEFAULT_MAX_EXPORT_ROWS + 1) + " ROWS ONLY"));
        OrdersExcelService.ExportResult export = ordersExcelService.export(orders);

        ResponseEntity.BodyBuilder response = ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=orders.xlsx")
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
        if (export.isTruncated()) {
            response.header("X-Export-Truncated", "true");
        }
        return response.body(export.getData());
    }

    @PostMapping(value = "/orders/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("@perm.can('orders.import')")
    public ApiResponse<Map<String, Object>> importOrders(
            @PathVariable String serverId,
            @RequestParam("file") MultipartFile file) throws IOException {
        return ApiResponse.ok(ordersExcelService.importOrders(file.getInputStream()));
    }

    private QueryWrapper<Order> filter(String status, Integer customerId, Integer orderId,
                                       BigDecimal minAmount, BigDecimal maxAmount) {
        QueryWrapper<Order> wrapper = new QueryWrapper<>();
        wrapper.eq(StringUtils.hasText(status), "STATUS", status);
        wrapper.eq(customerId != null, "CUSTOMER_ID", customerId);
        wrapper.eq(orderId != null, "ORDER_ID", orderId);
        wrapper.ge(minAmount != null, "AMOUNT", minAmount);
        wrapper.le(maxAmount != null, "AMOUNT", maxAmount);
        return wrapper;
    }

    private BigDecimal decimal(Object value, String field) {
        if (value == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, field + " is required");
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, field + " is required");
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, field + " must be a number");
        }
    }

    private Integer integer(Object value, String field) {
        BigDecimal number = decimal(value, field);
        try {
            return number.intValueExact();
        } catch (ArithmeticException e) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, field + " must be an integer");
        }
    }
}
