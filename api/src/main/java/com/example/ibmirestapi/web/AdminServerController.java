package com.example.ibmirestapi.web;

import com.example.ibmirestapi.config.ServerPoolManager;
import com.example.ibmirestapi.config.ServerProperties;
import com.example.ibmirestapi.control.ServerAdminService;
import com.example.ibmirestapi.web.dto.ServerUpsertRequest;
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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/servers")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
public class AdminServerController {

    private final ServerProperties serverProperties;
    private final ServerAdminService serverAdminService;
    private final ServerPoolManager serverPoolManager;

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> servers() {
        List<Map<String, Object>> result = new ArrayList<>();
        serverProperties.getServers().forEach((serverId, def) -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("serverId", serverId);
            item.put("description", def.getDescription());
            item.put("host", def.getHost());
            item.put("defaultLibrary", def.getDefaultLibrary());
            item.put("capabilities", def.getCapabilities());
            item.put("allowedTables", def.getAllowedTables());
            item.put("mock", def.isMock());
            item.put("poolSize", def.getPoolSize());
            result.add(item);
        });
        return ApiResponse.ok(result);
    }

    /**
     * Writes the registry entry to the control database. Connection pools are
     * created at startup, so the change only takes effect after a restart; the
     * response therefore contains {@code restartRequired: true}.
     */
    @PostMapping
    public ApiResponse<Map<String, Object>> create(
            @RequestBody ServerUpsertRequest request,
            JwtAuthenticationToken authentication) {
        return ApiResponse.ok(serverAdminService.create(request, subject(authentication)));
    }

    @PatchMapping("/{serverId}")
    public ApiResponse<Map<String, Object>> update(
            @PathVariable String serverId,
            @RequestBody(required = false) Map<String, Object> patch,
            JwtAuthenticationToken authentication) {
        return ApiResponse.ok(serverAdminService.update(serverId, patch, subject(authentication)));
    }

    @DeleteMapping("/{serverId}")
    public ApiResponse<Map<String, Object>> delete(
            @PathVariable String serverId,
            JwtAuthenticationToken authentication) {
        return ApiResponse.ok(serverAdminService.delete(serverId, subject(authentication)));
    }

    /**
     * Rebuilds the connection pool of one server from the current registry
     * and swaps it in without stopping the application.
     */
    @PostMapping("/{serverId}/reload")
    public ApiResponse<Map<String, Object>> reload(@PathVariable String serverId) {
        serverPoolManager.reload(serverId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("serverId", serverId.toUpperCase(Locale.ROOT));
        result.put("restartRequired", false);
        return ApiResponse.ok(result);
    }

    private String subject(JwtAuthenticationToken authentication) {
        return authentication.getToken().getSubject();
    }
}
