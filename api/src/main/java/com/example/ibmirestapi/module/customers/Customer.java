package com.example.ibmirestapi.module.customers;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("CUSTLIB.CUSTOMERS")
public class Customer {

    @TableId("CUSTOMER_ID")
    private Integer customerId;

    private String name;

    private String region;

    @TableField("CREDIT_LIMIT")
    private BigDecimal creditLimit;

    @TableField("CREATED_AT")
    private LocalDateTime createdAt;
}
