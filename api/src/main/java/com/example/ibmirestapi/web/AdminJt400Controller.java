package com.example.ibmirestapi.web;

import com.example.ibmirestapi.control.Jt400WhitelistAdminService;
import com.example.ibmirestapi.web.dto.Jt400WhitelistRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Maintains the jt400 command/program allow-lists in the control database.
 *
 * <p>These endpoints only manage the lists; there is intentionally no endpoint
 * that executes a command or program.
 */
@RestController
@RequestMapping("/api/v1/admin/jt400")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
public class AdminJt400Controller {

    private final Jt400WhitelistAdminService adminService;

    @GetMapping("/commands")
    public ApiResponse<List<Map<String, Object>>> commands() {
        return ApiResponse.ok(adminService.listCommands());
    }

    @PostMapping("/commands")
    public ApiResponse<Map<String, Object>> addCommand(
            @RequestBody Jt400WhitelistRequest request,
            JwtAuthenticationToken authentication) {
        return ApiResponse.ok(adminService.addCommand(request, subject(authentication)));
    }

    @DeleteMapping("/commands/{id}")
    public ApiResponse<Map<String, Object>> deleteCommand(
            @PathVariable String id,
            JwtAuthenticationToken authentication) {
        return ApiResponse.ok(adminService.deleteCommand(id, subject(authentication)));
    }

    @GetMapping("/programs")
    public ApiResponse<List<Map<String, Object>>> programs() {
        return ApiResponse.ok(adminService.listPrograms());
    }

    @PostMapping("/programs")
    public ApiResponse<Map<String, Object>> addProgram(
            @RequestBody Jt400WhitelistRequest request,
            JwtAuthenticationToken authentication) {
        return ApiResponse.ok(adminService.addProgram(request, subject(authentication)));
    }

    @DeleteMapping("/programs/{id}")
    public ApiResponse<Map<String, Object>> deleteProgram(
            @PathVariable String id,
            JwtAuthenticationToken authentication) {
        return ApiResponse.ok(adminService.deleteProgram(id, subject(authentication)));
    }

    private String subject(JwtAuthenticationToken authentication) {
        return authentication.getToken().getSubject();
    }
}
