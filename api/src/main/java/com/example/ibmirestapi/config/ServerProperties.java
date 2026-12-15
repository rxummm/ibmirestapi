package com.example.ibmirestapi.config;

import lombok.Data;
import lombok.ToString;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Data
@Component
@ConfigurationProperties(prefix = "app")
public class ServerProperties {

    private Map<String, ServerDef> servers = new LinkedHashMap<>();

    /** Seconds to wait for in-flight connections before closing a replaced pool. */
    private int poolDrainSeconds = 60;

    @Data
    public static class ServerDef {
        private String description;
        private String defaultLibrary;
        private List<String> capabilities = new ArrayList<>();
        private List<String> allowedTables = new ArrayList<>();
        /**
         * Per-server physical table mapping (logical entity name to full table
         * name). Entries override the global {@code app.tables.*} defaults.
         */
        private Map<String, String> tables = new LinkedHashMap<>();
        private boolean mock;
        private String jdbcUrl;
        private String host;
        private String username;
        @ToString.Exclude
        private String password;
        private int poolSize = 3;

        public String resolveJdbcUrl() {
            if (jdbcUrl != null && !jdbcUrl.isBlank()) {
                return jdbcUrl;
            }
            return "jdbc:as400://" + host + ";prompt=false;translate binary=true";
        }
    }
}
