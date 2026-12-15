package com.example.ibmirestapi.config;

import lombok.Data;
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
}
