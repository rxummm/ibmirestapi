package com.example.ibmirestapi.web;

import com.example.ibmirestapi.control.NotificationService;
import com.example.ibmirestapi.control.NotificationStreamService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;

/**
 * Notification centre for the logged-in user. The subject always comes from
 * the JWT; ids supplied by the caller are additionally scoped to that user.
 */
@RestController
@RequestMapping("/api/v1/user/notifications")
@RequiredArgsConstructor
public class UserNotificationController {

    private final NotificationService notificationService;
    private final NotificationStreamService notificationStreamService;

    /**
     * Server-Sent Events stream: an initial unread count, then unread and
     * notification events whenever this user's notifications change.
     */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(JwtAuthenticationToken authentication) {
        String username = authentication.getToken().getSubject();
        return notificationStreamService.register(username, notificationService.unreadCount(username));
    }

    @GetMapping
    public ApiResponse<Map<String, Object>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            JwtAuthenticationToken authentication) {
        return ApiResponse.ok(notificationService.list(
                authentication.getToken().getSubject(), page, size));
    }

    @GetMapping("/unread-count")
    public ApiResponse<Map<String, Object>> unreadCount(JwtAuthenticationToken authentication) {
        long count = notificationService.unreadCount(authentication.getToken().getSubject());
        return ApiResponse.ok(Map.of("count", count));
    }

    @PostMapping("/{id}/read")
    public ApiResponse<Map<String, String>> markRead(
            @PathVariable String id,
            JwtAuthenticationToken authentication) {
        notificationService.markRead(id, authentication.getToken().getSubject());
        return ApiResponse.ok(Map.of("message", "已读"));
    }

    @PostMapping("/read-all")
    public ApiResponse<Map<String, Object>> markAllRead(JwtAuthenticationToken authentication) {
        int updated = notificationService.markAllRead(authentication.getToken().getSubject());
        return ApiResponse.ok(Map.of("updated", updated));
    }
}
