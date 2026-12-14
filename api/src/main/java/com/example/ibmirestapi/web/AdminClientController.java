package com.example.ibmirestapi.web;

import com.example.ibmirestapi.config.SecurityProperties;
import com.example.ibmirestapi.control.ClientAdminService;
import com.example.ibmirestapi.web.dto.ClientCreateRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/admin/clients")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
public class AdminClientController {

    private final SecurityProperties securityProperties;
    private final ClientAdminService clientAdminService;

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> clients() {
        List<Map<String, Object>> result = securityProperties.getClients().stream()
                .map(client -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("clientId", client.getId());
                    item.put("secretMasked", "****");
                    item.put("scopes", client.getScopes());
                    item.put("servers", client.getServers());
                    return item;
                })
                .collect(Collectors.toList());
        return ApiResponse.ok(result);
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> create(
            @RequestBody ClientCreateRequest request,
            JwtAuthenticationToken authentication) {
        return ApiResponse.ok(clientAdminService.create(request, authentication.getToken().getSubject()));
    }

    @PatchMapping("/{clientId}")
    public ApiResponse<Map<String, Object>> update(
            @PathVariable String clientId,
            @RequestBody(required = false) Map<String, Object> patch,
            JwtAuthenticationToken authentication) {
        return ApiResponse.ok(clientAdminService.update(clientId, patch, authentication.getToken().getSubject()));
    }

    @PostMapping("/{clientId}/rotate-secret")
    public ApiResponse<Map<String, Object>> rotateSecret(
            @PathVariable String clientId,
            JwtAuthenticationToken authentication) {
        return ApiResponse.ok(clientAdminService.rotateSecret(clientId, authentication.getToken().getSubject()));
    }

    @DeleteMapping("/{clientId}")
    public ApiResponse<Map<String, Object>> disable(
            @PathVariable String clientId,
            JwtAuthenticationToken authentication) {
        return ApiResponse.ok(clientAdminService.disable(clientId, authentication.getToken().getSubject()));
    }
}
