package com.example.ibmirestapi.audit;

import lombok.Data;

import java.time.Instant;

@Data
public class AuditEvent {

    private final Instant eventTime = Instant.now();
    private String eventType;
    private String clientId;
    private String serverId;
    private String method;
    private String uri;
    private Integer status;
    private String traceId;
    private String toolName;
    private String detail;
    private Long durationMs;

    public static AuditEvent request(String clientId, String serverId, String method, String uri,
                                     int status, String traceId, String toolName, String detail,
                                     long durationMs) {
        AuditEvent event = new AuditEvent();
        event.setEventType("REQUEST");
        event.setClientId(truncate(clientId, 80));
        event.setServerId(truncate(serverId, 20));
        event.setMethod(truncate(method, 10));
        event.setUri(truncate(uri, 255));
        event.setStatus(status);
        event.setTraceId(truncate(traceId, 64));
        event.setToolName(truncate(toolName, 40));
        event.setDetail(truncate(detail, 500));
        event.setDurationMs(durationMs);
        return event;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
