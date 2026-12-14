package com.example.ibmirestapi.web.dto;

import lombok.Data;

@Data
public class UserPasswordChangeRequest {

    private char[] currentPassword;
    private char[] newPassword;
    private char[] confirmPassword;
}
