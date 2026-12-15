package com.example.ibmirestapi.module.orders;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 订单查询参数：分页与 keyset 游标共用，XML mapper 按需拼接。
 */
@Data
public class OrderQuery {

    private String status;
    private Integer customerId;
    private Integer orderId;
    private BigDecimal minAmount;
    private BigDecimal maxAmount;

    /** keyset 游标：只取 ORDER_ID 大于该值的记录。 */
    private Integer afterOrderId;

    /** 非空时使用 OFFSET 分页；为空时用于游标分页。 */
    private Long offset;

    private long size;
}
