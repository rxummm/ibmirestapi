package com.example.ibmirestapi.web;

import com.example.ibmirestapi.security.MfaService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * TOTP enrolment for the logged-in user (their own factor only).
 */
@RestController
@RequestMapping("/api/v1/user/mfa")
@RequiredArgsConstructor
public class UserMfaController {

    private final MfaService mfaService;

    @PostMapping("/enroll")
    public ApiResponse<Map<String, Object>> enroll(JwtAuthenticationToken authentication) {
        return ApiResponse.ok(mfaService.enroll(authentication.getToken().getSubject()));
    }

    @PostMapping("/verify")
    public ApiResponse<Map<String, Object>> verify(
            @RequestBody Map<String, String> body,
            JwtAuthenticationToken authentication) {
        mfaService.verify(authentication.getToken().getSubject(), body == null ? null : body.get("code"));
        return ApiResponse.ok(Map.of("enabled", true));
    }

    @PostMapping("/disable")
    public ApiResponse<Map<String, Object>> disable(
            @RequestBody Map<String, String> body,
            JwtAuthenticationToken authentication) {
        mfaService.disable(authentication.getToken().getSubject(), body == null ? null : body.get("code"));
        return ApiResponse.ok(Map.of("enabled", false));
    }
}
