package com.example.ibmirestapi.web;

import com.example.ibmirestapi.service.GenericQueryService;
import com.example.ibmirestapi.service.MetadataService;
import com.example.ibmirestapi.config.ServerProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/servers/{serverId}")
@RequiredArgsConstructor
public class CoreController {

    private final MetadataService metadataService;
    private final GenericQueryService genericQueryService;
    private final ServerProperties serverProperties;

    @GetMapping("/ibmi/system")
    @PreAuthorize("@perm.canAny('core.home','core.data','core.query')")
    public ApiResponse<Map<String, Object>> system(@PathVariable String serverId) {
        return ApiResponse.ok(metadataService.systemInfo(serverId));
    }

    @GetMapping("/ibmi/libraries")
    @PreAuthorize("@perm.canAny('core.home','core.data','core.query')")
    public ApiResponse<List<String>> libraries(@PathVariable String serverId) {
        return ApiResponse.ok(metadataService.libraries(serverId));
    }

    @GetMapping("/ibmi/{lib}/tables")
    @PreAuthorize("@perm.canAny('core.home','core.data','core.query')")
    public ApiResponse<List<String>> tables(@PathVariable String serverId, @PathVariable String lib) {
        List<String> tables = metadataService.tables(serverId, lib);
        ServerProperties.ServerDef server = serverProperties.getServers().get(serverId);
        if (server == null) {
            return ApiResponse.ok(tables);
        }
        // 只展示该服务器白名单内允许查询的表，避免点了才报 TABLE_NOT_ALLOWED。
        String prefix = lib.toUpperCase() + ".";
        List<String> allowed = server.getAllowedTables().stream()
                .filter(entry -> entry.toUpperCase().startsWith(prefix))
                .map(entry -> entry.substring(prefix.length()).toUpperCase())
                .collect(Collectors.toList());
        return ApiResponse.ok(tables.stream()
                .filter(table -> allowed.contains(table.toUpperCase()))
                .collect(Collectors.toList()));
    }

    @GetMapping("/{lib}/{table}")
    @PreAuthorize("@perm.canAny('core.home','core.data','core.query')")
    public ApiResponse<PageResult> query(
            @PathVariable String serverId,
            @PathVariable String lib,
            @PathVariable String table,
            @RequestParam(defaultValue = "0") long page,
            @RequestParam(defaultValue = "20") long size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(genericQueryService.query(serverId, lib, table, page, size, sort));
    }
}
