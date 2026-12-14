package com.example.ibmirestapi.web;

import com.example.ibmirestapi.security.UserAuthService;
import com.example.ibmirestapi.service.MenuService;
import com.example.ibmirestapi.web.dto.MenuNode;
import com.example.ibmirestapi.web.dto.UserLoginRequest;
import com.example.ibmirestapi.web.dto.UserLoginResponse;
import com.example.ibmirestapi.web.dto.UserPasswordChangeRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/user")
@RequiredArgsConstructor
public class UserAuthController {

    private final UserAuthService userAuthService;
    private final MenuService menuService;

    @PostMapping("/auth/login")
    public UserLoginResponse login(@RequestBody UserLoginRequest request) {
        return userAuthService.login(request.getServerId(), request.getUsername(), request.getPassword());
    }

    @PostMapping("/auth/refresh")
    @PreAuthorize("isAuthenticated()")
    public UserLoginResponse refresh(JwtAuthenticationToken authentication) {
        return userAuthService.refresh(authentication.getToken());
    }

    @GetMapping("/auth/me")
    public ApiResponse<Map<String, Object>> me(JwtAuthenticationToken authentication) {
        return ApiResponse.ok(userAuthService.me(authentication.getToken()));
    }

    @GetMapping("/menus")
    public ApiResponse<List<MenuNode>> menus(JwtAuthenticationToken authentication) {
        String serverId = authentication.getToken().getClaimAsString("auth_server");
        return ApiResponse.ok(menuService.menusFor(serverId, authentication.getToken().getSubject()));
    }

    @PostMapping("/auth/password")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Map<String, String>> changePassword(
            @RequestBody UserPasswordChangeRequest request,
            JwtAuthenticationToken authentication) {
        userAuthService.changePassword(request, authentication.getToken());
        return ApiResponse.ok(Map.of("message", "密码已修改"));
    }
}
