package com.example.ibmirestapi.module.orders;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * One changed field of an order update, kept for the order history view.
 */
@Data
@TableName("ORDERLIB.ORDER_HISTORY")
public class OrderHistory {

    @TableId("ID")
    private String id;

    @TableField("ORDER_ID")
    private Integer orderId;

    @TableField("CHANGED_AT")
    private LocalDateTime changedAt;

    @TableField("CHANGED_BY")
    private String changedBy;

    @TableField("FIELD_NAME")
    private String fieldName;

    @TableField("OLD_VALUE")
    private String oldValue;

    @TableField("NEW_VALUE")
    private String newValue;
}
