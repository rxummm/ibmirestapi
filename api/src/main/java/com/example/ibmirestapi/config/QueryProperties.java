package com.example.ibmirestapi.config;

import com.example.ibmirestapi.control.SettingService;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Tuning for database access. A query that takes longer than
 * {@code app.query.slow-threshold-ms} is logged as a SLOW QUERY warning.
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.query")
public class QueryProperties {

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
     * otherwise the configured default. 0 disables slow-query logging.
     */
    public long effectiveSlowThresholdMs() {
        return settingService == null ? slowThresholdMs
                : settingService.getLong(SettingService.QUERY_SLOW_THRESHOLD_MS, slowThresholdMs);
    }
}
