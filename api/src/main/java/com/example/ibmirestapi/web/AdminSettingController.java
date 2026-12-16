package com.example.ibmirestapi.web;

import com.example.ibmirestapi.control.SettingAdminService;
import com.example.ibmirestapi.control.SettingService;
import com.example.ibmirestapi.web.dto.SettingUpdateRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Runtime settings stored in the control database.
 *
 * <p>GET lists every row; PUT upserts one value; DELETE removes an override so
 * the application.yml default applies again. Every write is audited with the
 * old and the new value.
 */
@RestController
@RequestMapping("/api/v1/admin/settings")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
public class AdminSettingController {

    private final SettingAdminService settingAdminService;

    @GetMapping
    public ApiResponse<List<SettingService.Setting>> list() {
        return ApiResponse.ok(settingAdminService.list());
    }

    @PutMapping("/{key}")
    public ApiResponse<Map<String, Object>> update(
            @PathVariable String key,
            @RequestBody(required = false) SettingUpdateRequest request,
            JwtAuthenticationToken authentication) {
        String value = request == null ? null : request.getValue();
        return ApiResponse.ok(settingAdminService.update(key, value, subject(authentication)));
    }

    @DeleteMapping("/{key}")
    public ApiResponse<Map<String, Object>> delete(
            @PathVariable String key,
            JwtAuthenticationToken authentication) {
        return ApiResponse.ok(settingAdminService.delete(key, subject(authentication)));
    }

    private String subject(JwtAuthenticationToken authentication) {
        return authentication.getToken().getSubject();
    }
}
