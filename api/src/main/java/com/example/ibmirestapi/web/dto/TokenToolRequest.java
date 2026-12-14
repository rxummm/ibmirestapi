package com.example.ibmirestapi.web.dto;

import lombok.Data;

@Data
public class TokenToolRequest {

    private String clientId;
    private String scope;
}
