package com.example.ibmirestapi.web.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class AdminLoginResponse {

    private String accessToken;
    private String tokenType;
    private long expiresIn;
    private String username;
    private String serverId;
    private String scope;
}
