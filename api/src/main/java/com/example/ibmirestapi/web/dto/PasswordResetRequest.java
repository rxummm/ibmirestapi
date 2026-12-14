package com.example.ibmirestapi.web.dto;

import lombok.Data;

@Data
public class PasswordResetRequest {

    private char[] newPassword;
    private char[] confirmPassword;
    private String reason;
    private boolean forceChangeAtNextLogin;
}
