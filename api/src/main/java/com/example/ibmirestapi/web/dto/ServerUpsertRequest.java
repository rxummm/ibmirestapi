package com.example.ibmirestapi.web.dto;

import lombok.Data;

import java.util.List;

/**
 * Body of POST /api/v1/admin/servers. PATCH accepts a partial JSON object with
 * the same field names.
 */
@Data
public class ServerUpsertRequest {

    private String serverId;
    private String description;
    private String host;
    private String defaultLibrary;
    private boolean mock;
    private Integer poolSize;
    private List<String> capabilities;
    private List<String> allowedTables;
    private String jdbcUrl;
}
