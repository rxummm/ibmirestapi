package com.example.ibmirestapi.web;

import com.example.ibmirestapi.security.PasswordService;
import com.example.ibmirestapi.web.dto.PasswordResetRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/servers/{serverId}/users/{username}")
@RequiredArgsConstructor
public class AdminPasswordController {

    private final PasswordService passwordService;

    @PostMapping("/password-reset")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
    public ApiResponse<Map<String, String>> resetPassword(
            @PathVariable String serverId,
            @PathVariable String username,
            @RequestBody PasswordResetRequest request,
            JwtAuthenticationToken authentication) {
        passwordService.resetPassword(serverId, username, request, authentication.getToken());
        return ApiResponse.ok(Map.of("message", "密码已修改"));
    }
}
