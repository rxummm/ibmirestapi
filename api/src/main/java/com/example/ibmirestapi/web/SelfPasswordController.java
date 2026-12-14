package com.example.ibmirestapi.web;

import com.example.ibmirestapi.security.PasswordService;
import com.example.ibmirestapi.web.dto.SelfPasswordChangeRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequiredArgsConstructor
public class SelfPasswordController {

    private final PasswordService passwordService;

    /**
     * Used by the ibmiops console: a user changes their own password.
     */
    @PostMapping("/api/v1/auth/password")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.read')")
    public ApiResponse<Map<String, String>> changePassword(
            @RequestBody SelfPasswordChangeRequest request,
            JwtAuthenticationToken authentication) {
        passwordService.changeOwnPassword(request, authentication.getToken());
        return ApiResponse.ok(Map.of("message", "密码已修改"));
    }
}
