package com.example.ibmirestapi.web.dto;

import lombok.Data;

@Data
public class AdminLoginRequest {

    private String serverId;
    private String username;
    private char[] password;
}
