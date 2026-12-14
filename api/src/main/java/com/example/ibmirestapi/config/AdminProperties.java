package com.example.ibmirestapi.config;

import lombok.Data;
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

    @Data
    public static class ResetAccount {
        private String username;
        @lombok.ToString.Exclude
        private String password;
    }
}
