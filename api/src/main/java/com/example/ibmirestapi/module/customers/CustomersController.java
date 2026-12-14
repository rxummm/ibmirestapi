package com.example.ibmirestapi.module.customers;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.example.ibmirestapi.capability.RequiresCapability;
import com.example.ibmirestapi.web.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Customers module. Only available on IBM i servers that declare the
 * "customers" capability (for example US400HKD).
 */
@RestController
@RequestMapping("/api/v1/servers/{serverId}")
@RequiredArgsConstructor
@RequiresCapability("customers")
public class CustomersController {

    private final CustomersMapper customersMapper;

    @GetMapping("/customers")
    @PreAuthorize("hasAuthority('SCOPE_customers.read')")
    public ApiResponse<Map<String, Object>> list(
            @PathVariable String serverId,
            @RequestParam(defaultValue = "0") long page,
            @RequestParam(defaultValue = "10") long size) {
        long safePage = Math.max(page, 0);
        long safeSize = Math.min(Math.max(size, 1), 100);
        long offset = safePage * safeSize;

        long total = customersMapper.selectCount(null);
        List<Customer> records = customersMapper.selectList(new QueryWrapper<Customer>()
                .orderByAsc("CUSTOMER_ID")
                .last("OFFSET " + offset + " ROWS FETCH NEXT " + safeSize + " ROWS ONLY"));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("content", records);
        result.put("page", safePage);
        result.put("size", safeSize);
        result.put("totalElements", total);
        return ApiResponse.ok(result);
    }
}
