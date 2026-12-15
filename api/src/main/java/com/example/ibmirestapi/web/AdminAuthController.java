package com.example.ibmirestapi.web;

import com.example.ibmirestapi.config.ServerProperties;
import com.example.ibmirestapi.security.AdminAuthService;
import com.example.ibmirestapi.web.dto.AdminLoginRequest;
import com.example.ibmirestapi.web.dto.AdminLoginResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/admin/auth")
@RequiredArgsConstructor
public class AdminAuthController {

    private final AdminAuthService adminAuthService;
    private final ServerProperties serverProperties;

    /**
     * Minimal server list for the login page (no token yet).
     */
    @GetMapping("/servers")
    public ApiResponse<List<Map<String, String>>> servers() {
        List<Map<String, String>> servers = serverProperties.getServers().entrySet().stream()
                .map(entry -> {
                    Map<String, String> item = new LinkedHashMap<>();
                    item.put("serverId", entry.getKey());
                    item.put("description", entry.getValue().getDescription() == null
                            ? "" : entry.getValue().getDescription());
                    return item;
                })
                .collect(Collectors.toList());
        return ApiResponse.ok(servers);
    }

    @PostMapping("/login")
    public AdminLoginResponse login(@RequestBody AdminLoginRequest request) {
        return adminAuthService.login(request.getServerId(), request.getUsername(), request.getPassword());
    }

    /**
     * Reissues an admin token for an already authenticated admin JWT.
     */
    @PostMapping("/refresh")
    @PreAuthorize("isAuthenticated()")
    public AdminLoginResponse refresh(JwtAuthenticationToken authentication) {
        return adminAuthService.refresh(authentication.getToken());
    }

    @GetMapping("/me")
    public ApiResponse<Map<String, Object>> me(JwtAuthenticationToken authentication) {
        return ApiResponse.ok(adminAuthService.me(authentication.getToken()));
    }
}
