package com.example.ibmirestapi.config;

import lombok.Data;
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
}
