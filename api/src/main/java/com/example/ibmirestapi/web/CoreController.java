package com.example.ibmirestapi.web;

import com.example.ibmirestapi.service.GenericQueryService;
import com.example.ibmirestapi.service.MetadataService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/servers/{serverId}")
@RequiredArgsConstructor
public class CoreController {

    private final MetadataService metadataService;
    private final GenericQueryService genericQueryService;

    @GetMapping("/ibmi/system")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.read')")
    public ApiResponse<Map<String, Object>> system(@PathVariable String serverId) {
        return ApiResponse.ok(metadataService.systemInfo(serverId));
    }

    @GetMapping("/ibmi/libraries")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.read')")
    public ApiResponse<List<String>> libraries(@PathVariable String serverId) {
        return ApiResponse.ok(metadataService.libraries());
    }

    @GetMapping("/ibmi/{lib}/tables")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.read')")
    public ApiResponse<List<String>> tables(@PathVariable String serverId, @PathVariable String lib) {
        return ApiResponse.ok(metadataService.tables(lib));
    }

    @GetMapping("/{lib}/{table}")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.read')")
    public ApiResponse<PageResult> query(
            @PathVariable String serverId,
            @PathVariable String lib,
            @PathVariable String table,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(genericQueryService.query(serverId, lib, table, page, size));
    }
}
