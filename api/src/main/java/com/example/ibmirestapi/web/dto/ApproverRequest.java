package com.example.ibmirestapi.web.dto;

import lombok.Data;

/**
 * Create payload for an ACCESS_APPROVER row.
 * {@code scopeType} is ALL, ZONE or GROUP; {@code username} is the approver.
 */
@Data
public class ApproverRequest {

    private String scopeType;
    private String scopeId;
    private String username;
    private String remark;
}
