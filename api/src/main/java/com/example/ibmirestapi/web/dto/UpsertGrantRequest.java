package com.example.ibmirestapi.web.dto;

import lombok.Data;

import java.time.Instant;

@Data
public class UpsertGrantRequest {

    private String subjectType;
    private String subjectId;
    private String menuKey;
    private String serverId;
    private String cap;
    private String reason;
    private Instant expiryAt;
}
