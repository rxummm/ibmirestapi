package com.example.ibmirestapi.web;

import com.example.ibmirestapi.config.AuditProperties;
import com.example.ibmirestapi.config.ServerProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.lang.management.ManagementFactory;
import java.lang.management.RuntimeMXBean;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/system")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
public class AdminSystemController {

    private final ServerProperties serverProperties;
    private final AuditProperties auditProperties;

    @Value("${spring.application.name:ibmirestapi}")
    private String applicationName;

    @GetMapping
    public ApiResponse<Map<String, Object>> system() {
        RuntimeMXBean runtime = ManagementFactory.getRuntimeMXBean();

        Map<String, Object> info = new LinkedHashMap<>();
        info.put("application", applicationName);
        info.put("version", getClass().getPackage() == null
                ? "dev" : String.valueOf(getClass().getPackage().getImplementationVersion()));
        info.put("javaVersion", System.getProperty("java.version"));
        info.put("javaVendor", System.getProperty("java.vendor"));
        info.put("os", System.getProperty("os.name") + " " + System.getProperty("os.version"));
        info.put("startedAt", Instant.ofEpochMilli(runtime.getStartTime()));
        info.put("uptimeSeconds", runtime.getUptime() / 1000);
        info.put("auditEnabled", auditProperties.isEnabled());

        List<Map<String, Object>> servers = new ArrayList<>();
        serverProperties.getServers().forEach((serverId, def) -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("serverId", serverId);
            item.put("mock", def.isMock());
            item.put("configured", def.isMock() || (def.getHost() != null && !def.getHost().isBlank()));
            item.put("capabilities", def.getCapabilities());
            servers.add(item);
        });
        info.put("servers", servers);
        return ApiResponse.ok(info);
    }
}
