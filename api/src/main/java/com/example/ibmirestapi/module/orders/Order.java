package com.example.ibmirestapi.module.orders;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Set;

@Data
@TableName("ORDERLIB.ORDERS")
public class Order {

    /** Status values accepted by the write and import paths. */
    public static final Set<String> VALID_STATUSES = Set.of("OPEN", "SHIPPED", "CLOSED");

    @TableId("ORDER_ID")
    private Integer orderId;

    @TableField("CUSTOMER_ID")
    private Integer customerId;

    private String status;

    private BigDecimal amount;

    @TableField("CREATED_AT")
    private LocalDateTime createdAt;

    @Version
    @TableField("VERSION")
    private Integer version;
}
