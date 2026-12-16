package com.example.ibmirestapi.config;

import com.example.ibmirestapi.control.SettingService;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Access-request settings.
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.access")
public class AccessProperties {

    /**
     * Days a user has to wait before requesting the same menu again after a
     * rejection. 0 disables the cooldown.
     */
    private int rejectCooldownDays = 7;

    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private SettingService settingService;

    @Autowired
    public void setSettingService(SettingService settingService) {
        this.settingService = settingService;
    }

    /**
     * Effective cooldown: the control-database override when present,
     * otherwise the configured default.
     */
    public int effectiveRejectCooldownDays() {
        return settingService == null ? rejectCooldownDays
                : settingService.getInt(SettingService.ACCESS_REJECT_COOLDOWN_DAYS, rejectCooldownDays);
    }
}
