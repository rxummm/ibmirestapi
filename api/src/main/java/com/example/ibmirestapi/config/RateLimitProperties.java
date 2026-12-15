package com.example.ibmirestapi.config;

import lombok.Data;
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
}
