package com.example.ibmirestapi.control;

import java.util.Map;

/**
 * Published after a user's notification state changed. Keeps the notification
 * writer ({@link NotificationService}) independent from the SSE transport.
 */
public class NotificationChangedEvent {

    private final String username;
    private final Map<String, Object> notification;
    private final long unreadCount;

    public NotificationChangedEvent(String username, Map<String, Object> notification, long unreadCount) {
        this.username = username;
        this.notification = notification;
        this.unreadCount = unreadCount;
    }

    public String getUsername() {
        return username;
    }

    public Map<String, Object> getNotification() {
        return notification;
    }

    public long getUnreadCount() {
        return unreadCount;
    }
}
