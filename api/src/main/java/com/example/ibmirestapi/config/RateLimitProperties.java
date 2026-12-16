package com.example.ibmirestapi.config;

import com.example.ibmirestapi.control.SettingService;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.rate-limit")
public class RateLimitProperties {

    /**
     * Requests allowed per client (JWT subject) in a one-minute sliding
     * window. 0 disables the limit.
     */
    private int requestsPerMinute = 600;

    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private SettingService settingService;

    @Autowired
    public void setSettingService(SettingService settingService) {
        this.settingService = settingService;
    }

    /**
     * Effective limit: the control-database override when present, otherwise
     * the configured default.
     */
    public int effectiveRequestsPerMinute() {
        return settingService == null ? requestsPerMinute
                : settingService.getInt(SettingService.RATE_LIMIT_REQUESTS_PER_MINUTE, requestsPerMinute);
    }
}
