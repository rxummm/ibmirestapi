package com.example.ibmirestapi.config;

import com.example.ibmirestapi.control.SettingService;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@Data
@Component
@ConfigurationProperties(prefix = "app.admin")
public class AdminProperties {

    private Duration jwtTtl = Duration.ofMinutes(15);
    private boolean allowPrivilegedTargetReset = false;
    private int revokeBanDays = 90;
    private Map<String, ResetAccount> resetAccounts = new LinkedHashMap<>();

    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private SettingService settingService;

    @Autowired
    public void setSettingService(SettingService settingService) {
        this.settingService = settingService;
    }

    /**
     * Effective switch: the control-database override when present,
     * otherwise the configured default.
     */
    public boolean isPrivilegedTargetResetAllowed() {
        return settingService == null ? allowPrivilegedTargetReset
                : settingService.getBoolean(
                        SettingService.ADMIN_ALLOW_PRIVILEGED_TARGET_RESET, allowPrivilegedTargetReset);
    }

    @Data
    public static class ResetAccount {
        private String username;
        @lombok.ToString.Exclude
        private String password;
    }
}
