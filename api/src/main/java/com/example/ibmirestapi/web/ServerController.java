package com.example.ibmirestapi.web;

import com.example.ibmirestapi.config.ServerProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/servers")
@RequiredArgsConstructor
public class ServerController {

    private final ServerProperties serverProperties;

    @GetMapping
    @PreAuthorize("hasAuthority('SCOPE_ibmi.read')")
    public ApiResponse<List<Map<String, Object>>> servers() {
        List<String> allowed = allowedServers();
        List<Map<String, Object>> result = serverProperties.getServers().entrySet().stream()
                .filter(entry -> allowed == null || allowed.contains(entry.getKey()))
                .map(entry -> {
                    ServerProperties.ServerDef def = entry.getValue();
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("serverId", entry.getKey());
                    item.put("description", def.getDescription());
                    item.put("capabilities", def.getCapabilities());
                    item.put("mock", def.isMock());
                    return item;
                })
                .collect(Collectors.toList());
        return ApiResponse.ok(result);
    }

    /**
     * @return null when the client may see every server (ibmi.admin), otherwise the allowed list.
     */
    private List<String> allowedServers() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken) {
            Jwt jwt = ((JwtAuthenticationToken) authentication).getToken();
            String scope = jwt.getClaimAsString("scope");
            if (scope != null && Arrays.asList(scope.split(" ")).contains("ibmi.admin")) {
                return null;
            }
            return jwt.getClaimAsStringList("servers");
        }
        return null;
    }
}
