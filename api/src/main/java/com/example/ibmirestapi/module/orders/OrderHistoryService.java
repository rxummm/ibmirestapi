package com.example.ibmirestapi.module.orders;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Records field-level changes of an order update and reads them back.
 */
@Service
@RequiredArgsConstructor
public class OrderHistoryService {

    static final int MAX_VALUE_LENGTH = 200;
    static final int MAX_SUBJECT_LENGTH = 10;

    private final OrderHistoryMapper orderHistoryMapper;

    /**
     * Writes one row per business field that actually changed between the two
     * snapshots. The optimistic-lock version is not part of the history.
     */
    public void record(Order before, Order after, String changedBy) {
        String by = truncate(changedBy, MAX_SUBJECT_LENGTH);
        LocalDateTime changedAt = LocalDateTime.now();
        List<OrderHistory> rows = new ArrayList<>();

        add(rows, before.getOrderId(), "STATUS", before.getStatus(), after.getStatus(), by, changedAt);
        addAmount(rows, before.getOrderId(), before.getAmount(), after.getAmount(), by, changedAt);
        add(rows, before.getOrderId(), "CUSTOMER_ID",
                text(before.getCustomerId()), text(after.getCustomerId()), by, changedAt);

        rows.forEach(orderHistoryMapper::insert);
    }

    /** History of one order, newest change first. */
    public List<OrderHistory> history(Integer orderId) {
        return orderHistoryMapper.selectList(new QueryWrapper<OrderHistory>()
                .eq("ORDER_ID", orderId)
                .orderByDesc("CHANGED_AT"));
    }

    private void addAmount(List<OrderHistory> rows, Integer orderId, BigDecimal before, BigDecimal after,
                           String changedBy, LocalDateTime changedAt) {
        boolean same = before == null ? after == null : after != null && before.compareTo(after) == 0;
        if (same) {
            return;
        }
        add(rows, orderId, "AMOUNT", plain(before), plain(after), changedBy, changedAt);
    }

    private void add(List<OrderHistory> rows, Integer orderId, String field,
                     String oldValue, String newValue, String changedBy, LocalDateTime changedAt) {
        if (Objects.equals(oldValue, newValue)) {
            return;
        }
        OrderHistory row = new OrderHistory();
        row.setId(UUID.randomUUID().toString());
        row.setOrderId(orderId);
        row.setChangedAt(changedAt);
        row.setChangedBy(changedBy);
        row.setFieldName(field);
        row.setOldValue(truncate(oldValue, MAX_VALUE_LENGTH));
        row.setNewValue(truncate(newValue, MAX_VALUE_LENGTH));
        rows.add(row);
    }

    private String plain(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }

    private String text(Integer value) {
        return value == null ? null : String.valueOf(value);
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
