package com.example.ibmirestapi.module.orders;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * File attached to an order. The binary content is never serialized in JSON
 * responses (list/upload return metadata only; download streams the bytes).
 */
@Data
@TableName("ORDERLIB.ORDER_ATTACHMENT")
public class OrderAttachment {

    @TableId("ID")
    private String id;

    @TableField("ORDER_ID")
    private Integer orderId;

    private String filename;

    @TableField("CONTENT_TYPE")
    private String contentType;

    @TableField("FILE_SIZE")
    private Integer fileSize;

    @TableField("UPLOADED_BY")
    private String uploadedBy;

    @TableField("UPLOADED_AT")
    private LocalDateTime uploadedAt;

    /** Location in the external storage (IFS/local); empty for the Db2 BLOB mode. */
    @TableField("STORAGE_PATH")
    @JsonIgnore
    private String storagePath;

    @JsonIgnore
    private byte[] content;
}
