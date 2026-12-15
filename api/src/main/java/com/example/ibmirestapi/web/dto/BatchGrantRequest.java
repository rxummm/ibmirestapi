package com.example.ibmirestapi.web.dto;

import lombok.Data;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Data
public class BatchGrantRequest {

    private String subjectType;
    private List<String> subjectIds = new ArrayList<>();
    private List<String> menuKeys = new ArrayList<>();
    private String serverId;
    private String cap;
    private String reason;
    private Instant expiryAt;
}
