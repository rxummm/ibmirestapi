package com.example.ibmirestapi.web;

import com.example.ibmirestapi.control.UserPreferenceService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/user/preferences")
@RequiredArgsConstructor
public class UserPreferenceController {

    private final UserPreferenceService userPreferenceService;

    @GetMapping
    public ApiResponse<Map<String, String>> get(JwtAuthenticationToken authentication) {
        return ApiResponse.ok(userPreferenceService.get(authentication.getToken().getSubject()));
    }

    @PutMapping
    public ApiResponse<Map<String, String>> put(
            @RequestBody Map<String, String> preferences,
            JwtAuthenticationToken authentication) {
        return ApiResponse.ok(userPreferenceService.put(
                authentication.getToken().getSubject(), preferences));
    }
}
