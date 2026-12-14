package com.example.ibmirestapi.web.dto;

import lombok.Data;

import java.util.List;

/**
 * Body of POST /api/v1/admin/clients.
 */
@Data
public class ClientCreateRequest {

    private String clientId;
    private List<String> scopes;
    private List<String> servers;
}
