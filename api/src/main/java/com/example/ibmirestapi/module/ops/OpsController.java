package com.example.ibmirestapi.module.ops;

import com.example.ibmirestapi.capability.RequiresCapability;
import com.example.ibmirestapi.web.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Read-only IBM i operations endpoints for the administration console.
 *
 * <p>Only available on IBM i servers that declare the "ops" capability and
 * only for tokens carrying the {@code ibmi.admin} scope.
 */
@RestController
@RequestMapping("/api/v1/servers/{serverId}/ops")
@RequiredArgsConstructor
@RequiresCapability("ops")
public class OpsController {

    private final OpsService opsService;

    @GetMapping("/jobs")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
    public ApiResponse<Map<String, Object>> jobs(
            @PathVariable String serverId,
            @RequestParam(required = false) String jobUser,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(opsService.jobs(jobUser, status, page, size));
    }

    @GetMapping("/jobs/{jobNumber}/{jobUser}/{jobName}")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
    public ApiResponse<Map<String, Object>> job(
            @PathVariable String serverId,
            @PathVariable String jobNumber,
            @PathVariable String jobUser,
            @PathVariable String jobName) {
        return ApiResponse.ok(opsService.job(jobNumber, jobUser, jobName));
    }

    @GetMapping("/jobs/{jobNumber}/{jobUser}/{jobName}/log")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
    public ApiResponse<Map<String, Object>> jobLog(
            @PathVariable String serverId,
            @PathVariable String jobNumber,
            @PathVariable String jobUser,
            @PathVariable String jobName,
            @RequestParam(defaultValue = "0") long page,
            @RequestParam(defaultValue = "50") long size) {
        return ApiResponse.ok(opsService.jobLog(jobNumber, jobUser, jobName, page, size));
    }

    @GetMapping("/message-queues")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
    public ApiResponse<List<Map<String, Object>>> messageQueues(@PathVariable String serverId) {
        return ApiResponse.ok(opsService.messageQueues());
    }

    @GetMapping("/messages")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
    public ApiResponse<Map<String, Object>> messages(
            @PathVariable String serverId,
            @RequestParam(required = false) String queue,
            @RequestParam(required = false) Integer severity,
            @RequestParam(defaultValue = "0") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(opsService.messages(queue, severity, page, size));
    }

    @GetMapping("/performance")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
    public ApiResponse<Map<String, Object>> performance(@PathVariable String serverId) {
        return ApiResponse.ok(opsService.performance());
    }

    @GetMapping("/storage/asp")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
    public ApiResponse<List<Map<String, Object>>> aspInfo(@PathVariable String serverId) {
        return ApiResponse.ok(opsService.aspInfo());
    }

    @GetMapping("/storage/temp-storage")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
    public ApiResponse<List<Map<String, Object>>> tempStorage(@PathVariable String serverId) {
        return ApiResponse.ok(opsService.tempStorage());
    }

    @GetMapping("/users")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
    public ApiResponse<List<Map<String, Object>>> users(@PathVariable String serverId) {
        return ApiResponse.ok(opsService.users());
    }

    @GetMapping("/subsystems")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
    public ApiResponse<List<Map<String, Object>>> subsystems(@PathVariable String serverId) {
        return ApiResponse.ok(opsService.subsystems());
    }

    @GetMapping("/job-queues")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
    public ApiResponse<List<Map<String, Object>>> jobQueues(@PathVariable String serverId) {
        return ApiResponse.ok(opsService.jobQueues());
    }
}
