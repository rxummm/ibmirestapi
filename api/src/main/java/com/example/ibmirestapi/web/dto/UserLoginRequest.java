package com.example.ibmirestapi.web.dto;

import lombok.Data;

@Data
public class UserLoginRequest {

    private String serverId;
    private String username;
    private char[] password;
    /** TOTP code, required when the user has MFA enabled. */
    private String otp;
}
