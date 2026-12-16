package com.example.ibmirestapi.config;

import com.example.ibmirestapi.control.SettingService;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.springframework.beans.factory.annotation.Autowired;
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

    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private SettingService settingService;

    @Autowired
    public void setSettingService(SettingService settingService) {
        this.settingService = settingService;
    }

    public int effectiveWindowMinutes() {
        return settingService == null ? windowMinutes
                : settingService.getInt(SettingService.ALERT_WINDOW_MINUTES, windowMinutes);
    }

    public double effectiveErrorRateThreshold() {
        return settingService == null ? errorRateThreshold
                : settingService.getDouble(SettingService.ALERT_ERROR_RATE_THRESHOLD, errorRateThreshold);
    }

    public int effectiveMinRequests() {
        return settingService == null ? minRequests
                : settingService.getInt(SettingService.ALERT_MIN_REQUESTS, minRequests);
    }

    public int effectiveDedupMinutes() {
        return settingService == null ? dedupMinutes
                : settingService.getInt(SettingService.ALERT_DEDUP_MINUTES, dedupMinutes);
    }
}
