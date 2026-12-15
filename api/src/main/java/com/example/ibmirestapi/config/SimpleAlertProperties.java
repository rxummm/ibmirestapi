package com.example.ibmirestapi.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * In-app error-rate alerts derived from the audit log. No external
 * monitoring service is required.
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.monitoring.simple-alerts")
public class SimpleAlertProperties {

    private boolean enabled = true;
    /** How far back each check looks at AUDIT_LOG. */
    private int windowMinutes = 5;
    /** 5xx share (0..1) that triggers an alert. */
    private double errorRateThreshold = 0.05;
    /** Do not evaluate the ratio below this many requests. */
    private int minRequests = 10;
    /** Delay between two checks. */
    private Duration checkInterval = Duration.ofSeconds(60);
    /** Suppress repeated alerts of the same kind for this long. */
    private int dedupMinutes = 10;
}
