package com.example.ibmirestapi.web.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

@Data
@AllArgsConstructor
public class UserLoginResponse {

    private String accessToken;
    private String tokenType;
    private long expiresIn;
    private String username;
    private String serverId;
    private String scope;
    private List<String> permissions;
    private String refreshToken;
    private long refreshExpiresIn;
}
