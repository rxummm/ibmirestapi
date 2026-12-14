package com.example.ibmirestapi.module.orders;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("ORDERLIB.ORDERS")
public class Order {

    @TableId("ORDER_ID")
    private Integer orderId;

    @TableField("CUSTOMER_ID")
    private Integer customerId;

    private String status;

    private BigDecimal amount;

    @TableField("CREATED_AT")
    private LocalDateTime createdAt;
}
