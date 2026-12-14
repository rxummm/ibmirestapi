package com.example.ibmirestapi.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Data
@Component
@ConfigurationProperties(prefix = "app.cors")
public class CorsProperties {

    /**
     * Allowed browser origins. Empty means same-origin only (development uses
     * the Vite proxy, so no CORS is needed).
     */
    private List<String> allowedOrigins = new ArrayList<>();
}
