package com.example.ibmirestapi.web.dto;

import lombok.Data;

@Data
public class SelfPasswordChangeRequest {

    private String serverId;
    private String username;
    private char[] currentPassword;
    private char[] newPassword;
    private char[] confirmPassword;
}
