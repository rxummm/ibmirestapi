package com.example.ibmirestapi.web;

import com.example.ibmirestapi.control.AccessRequestService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/user/access")
@RequiredArgsConstructor
public class UserAccessController {

    private final AccessRequestService accessRequestService;

    @GetMapping("/catalog")
    public ApiResponse<List<Map<String, Object>>> catalog(JwtAuthenticationToken authentication) {
        String serverId = authentication.getToken().getClaimAsString("auth_server");
        return ApiResponse.ok(accessRequestService.catalog(authentication.getToken().getSubject(), serverId));
    }

    @PostMapping("/requests")
    public ApiResponse<Map<String, Object>> submit(
            @RequestBody Map<String, String> body,
            JwtAuthenticationToken authentication) {
        String serverId = authentication.getToken().getClaimAsString("auth_server");
        return ApiResponse.ok(accessRequestService.submit(
                authentication.getToken().getSubject(), serverId,
                body.get("menuKey"), body.get("reason"), body.get("requestType")));
    }

    @GetMapping("/granted")
    public ApiResponse<List<Map<String, Object>>> granted(JwtAuthenticationToken authentication) {
        return ApiResponse.ok(accessRequestService.granted(authentication.getToken().getSubject()));
    }

    @PostMapping("/requests/{id}/cancel")
    public ApiResponse<Map<String, String>> cancel(
            @PathVariable String id,
            JwtAuthenticationToken authentication) {
        accessRequestService.cancel(id, authentication.getToken().getSubject());
        return ApiResponse.ok(Map.of("message", "已撤回"));
    }

    @GetMapping("/requests")
    public ApiResponse<List<Map<String, Object>>> mine(JwtAuthenticationToken authentication) {
        return ApiResponse.ok(accessRequestService.mine(authentication.getToken().getSubject()));
    }
}
