package com.example.ibmirestapi.web;

import com.example.ibmirestapi.control.AccessGrantService;
import com.example.ibmirestapi.control.AccessRequestService;
import com.example.ibmirestapi.control.ApproverService;
import com.example.ibmirestapi.control.MenuAdminService;
import com.example.ibmirestapi.service.MenuService;
import com.example.ibmirestapi.web.dto.MenuNode;
import com.example.ibmirestapi.web.dto.ApproverRequest;
import com.example.ibmirestapi.web.dto.BatchGrantRequest;
import com.example.ibmirestapi.web.dto.MenuRequest;
import com.example.ibmirestapi.web.dto.UpsertGrantRequest;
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

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/access")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
public class AdminAccessController {

    private final AccessGrantService accessGrantService;
    private final AccessRequestService accessRequestService;
    private final MenuService menuService;
    private final MenuAdminService menuAdminService;
    private final ApproverService approverService;

    @GetMapping("/menus")
    public ApiResponse<List<MenuNode>> menus(JwtAuthenticationToken authentication) {
        return ApiResponse.ok(menuService.adminTree(authentication.getToken().getSubject()));
    }

    @PostMapping("/menus")
    public ApiResponse<Map<String, Object>> createMenu(
            @RequestBody MenuRequest request,
            JwtAuthenticationToken authentication) {
        return ApiResponse.ok(menuAdminService.create(request, authentication.getToken().getSubject()));
    }

    @PatchMapping("/menus/{menuKey}")
    public ApiResponse<Map<String, Object>> updateMenu(
            @PathVariable String menuKey,
            @RequestBody Map<String, Object> body,
            JwtAuthenticationToken authentication) {
        return ApiResponse.ok(menuAdminService.update(menuKey, body, authentication.getToken().getSubject()));
    }

    @DeleteMapping("/menus/{menuKey}")
    public ApiResponse<Map<String, String>> deleteMenu(
            @PathVariable String menuKey,
            JwtAuthenticationToken authentication) {
        menuAdminService.delete(menuKey, authentication.getToken().getSubject());
        return ApiResponse.ok(Map.of("message", "已删除"));
    }

    @GetMapping("/approvers")
    public ApiResponse<List<Map<String, Object>>> approvers() {
        return ApiResponse.ok(approverService.list());
    }

    @PostMapping("/approvers")
    public ApiResponse<Map<String, Object>> createApprover(
            @RequestBody ApproverRequest request,
            JwtAuthenticationToken authentication) {
        return ApiResponse.ok(approverService.create(request, authentication.getToken().getSubject()));
    }

    @DeleteMapping("/approvers/{id}")
    public ApiResponse<Map<String, String>> deleteApprover(
            @PathVariable String id,
            JwtAuthenticationToken authentication) {
        approverService.delete(id, authentication.getToken().getSubject());
        return ApiResponse.ok(Map.of("message", "已删除"));
    }

    @GetMapping("/grants")
    public ApiResponse<List<Map<String, Object>>> grants() {
        return ApiResponse.ok(accessGrantService.listGrants());
    }

    @PostMapping("/grants")
    public ApiResponse<Map<String, Object>> upsert(
            @RequestBody UpsertGrantRequest request,
            JwtAuthenticationToken authentication) {
        return ApiResponse.ok(accessGrantService.upsert(request, authentication.getToken().getSubject()));
    }

    @PostMapping("/grants/batch")
    public ApiResponse<Map<String, Object>> batchUpsert(
            @RequestBody BatchGrantRequest request,
            JwtAuthenticationToken authentication) {
        int count = accessGrantService.batchUpsert(request, authentication.getToken().getSubject());
        return ApiResponse.ok(Map.of("count", count));
    }

    @PostMapping("/grants/{id}/revoke")
    public ApiResponse<Map<String, String>> revoke(
            @PathVariable String id,
            JwtAuthenticationToken authentication) {
        accessGrantService.revoke(id, authentication.getToken().getSubject());
        return ApiResponse.ok(Map.of("message", "已撤销"));
    }

    @GetMapping("/requests")
    public ApiResponse<List<Map<String, Object>>> requests(JwtAuthenticationToken authentication) {
        return ApiResponse.ok(accessRequestService.inbox(authentication.getToken().getSubject()));
    }

    @PostMapping("/requests/{id}/approve")
    public ApiResponse<Map<String, String>> approve(
            @PathVariable String id,
            @RequestBody(required = false) Map<String, String> body,
            JwtAuthenticationToken authentication) {
        accessRequestService.approve(id, authentication.getToken().getSubject(),
                body == null ? null : body.get("note"));
        return ApiResponse.ok(Map.of("message", "已批准"));
    }

    @PostMapping("/requests/{id}/reject")
    public ApiResponse<Map<String, String>> reject(
            @PathVariable String id,
            @RequestBody(required = false) Map<String, String> body,
            JwtAuthenticationToken authentication) {
        accessRequestService.reject(id, authentication.getToken().getSubject(),
                body == null ? null : body.get("note"));
        return ApiResponse.ok(Map.of("message", "已拒绝"));
    }
}
