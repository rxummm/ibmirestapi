package com.example.ibmirestapi.config;

import com.example.ibmirestapi.control.SettingService;
import com.example.ibmirestapi.ibmi.Jt400Call;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;

/**
 * Tuning for jt400 calls. An operation that takes longer than
 * {@code app.jt400.slow-threshold-ms} is logged as a SLOW JT400 warning; 0
 * disables that.
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.jt400")
public class Jt400Properties {

    private long slowThresholdMs = 1000;

    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private SettingService settingService;

    @Autowired
    public void setSettingService(SettingService settingService) {
        this.settingService = settingService;
    }

    /**
     * Effective threshold: the control-database override when present,
     * otherwise the configured default.
     */
    public long effectiveSlowThresholdMs() {
        return settingService == null ? slowThresholdMs
                : settingService.getLong(SettingService.JT400_SLOW_THRESHOLD_MS, slowThresholdMs);
    }

    @PostConstruct
    public void apply() {
        // A supplier, not a snapshot: the control-database value can change at
        // runtime and is re-read (through the 30-second cache) on every call.
        Jt400Call.configure(this::effectiveSlowThresholdMs);
    }
}
