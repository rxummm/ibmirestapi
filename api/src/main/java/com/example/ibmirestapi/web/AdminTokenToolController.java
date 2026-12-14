package com.example.ibmirestapi.web;

import com.example.ibmirestapi.config.SecurityProperties;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.security.TokenResponse;
import com.example.ibmirestapi.security.TokenService;
import com.example.ibmirestapi.web.dto.TokenToolRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Issues a short-lived token for a registered client so an administrator can
 * inspect what that client would see, without knowing its secret.
 */
@RestController
@RequestMapping("/api/v1/admin/token-tool")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
public class AdminTokenToolController {

    private final SecurityProperties securityProperties;
    private final TokenService tokenService;

    @PostMapping
    public TokenResponse issue(@RequestBody TokenToolRequest request) {
        SecurityProperties.ClientDef client = securityProperties.getClients().stream()
                .filter(c -> c.getId().equals(request.getClientId()))
                .findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_CLIENT, "Unknown client"));

        Set<String> scopes = new LinkedHashSet<>();
        if (request.getScope() == null || request.getScope().isBlank()) {
            scopes.addAll(client.getScopes());
        } else {
            for (String scope : request.getScope().trim().split("\\s+")) {
                if (!client.getScopes().contains(scope)) {
                    throw new ApiException(ErrorCode.INVALID_SCOPE, "Client is not allowed scope: " + scope);
                }
                scopes.add(scope);
            }
        }

        Duration ttl = securityProperties.getJwt().getTtl();
        String token = tokenService.encodeToken(client.getId(), scopes, client.getServers(), ttl,
                Map.of("type", "tool"));
        return new TokenResponse(token, "Bearer", ttl.toSeconds(), String.join(" ", scopes));
    }
}
