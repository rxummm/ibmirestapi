package com.example.ibmirestapi.config;

import lombok.Data;
import lombok.ToString;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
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

        /**
         * Enables SSL for this server. The JDBC URL gets {@code secure=true}
         * (unless it already contains a {@code secure=} setting) and jt400
         * connections are created as {@code SecureAS400}. The IBM i side needs
         * a certificate (DCM) and the client JVM a truststore that trusts it.
         */
        private boolean secure;

        /** Hikari connection timeout in milliseconds. */
        private long connectionTimeoutMs = 10_000;

        /** Hikari idle timeout in milliseconds. */
        private long idleTimeoutMs = 600_000;

        /** Hikari maximum connection lifetime in milliseconds. */
        private long maxLifetimeMs = 1_800_000;

        /** Hikari leak detection threshold in milliseconds; 0 disables it. */
        private long leakDetectionThresholdMs;

        public String resolveJdbcUrl() {
            String url = jdbcUrl;
            if (url == null || url.isBlank()) {
                url = "jdbc:as400://" + host + ";prompt=false;translate binary=true";
            }
            if (secure && !url.toLowerCase(Locale.ROOT).contains("secure=")) {
                url = url + ";secure=true";
            }
            return url;
        }
    }
}
