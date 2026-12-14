package com.example.ibmirestapi.module.orders;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.ibmirestapi.capability.RequiresCapability;
import com.example.ibmirestapi.web.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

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

    @GetMapping("/orders")
    @PreAuthorize("hasAuthority('SCOPE_orders.read')")
    public ApiResponse<Page<Order>> list(
            @PathVariable String serverId,
            @RequestParam(defaultValue = "0") long page,
            @RequestParam(defaultValue = "10") long size) {
        long safePage = Math.max(page, 0);
        long safeSize = Math.min(Math.max(size, 1), 100);
        long offset = safePage * safeSize;

        long total = ordersMapper.selectCount(null);
        List<Order> records = ordersMapper.selectList(new QueryWrapper<Order>()
                .orderByAsc("ORDER_ID")
                .last("OFFSET " + offset + " ROWS FETCH NEXT " + safeSize + " ROWS ONLY"));

        Page<Order> result = new Page<>(safePage + 1, safeSize, total);
        result.setRecords(records);
        return ApiResponse.ok(result);
    }
}
