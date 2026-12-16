package com.example.ibmirestapi.control;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Runtime settings stored in the control database ({@code APP_SETTING}).
 *
 * <p>All rows are cached for 30 seconds; {@link #invalidate()} drops the cache
 * immediately after an administrative write. Typed getters fall back to the
 * caller's default (the application.yml / Properties value) when the control
 * database is unavailable, the key does not exist or the stored value cannot
 * be parsed.
 */
@Slf4j
@Service
public class SettingService {

    public static final String RATE_LIMIT_REQUESTS_PER_MINUTE = "rate-limit.requests-per-minute";
    public static final String ACCESS_REJECT_COOLDOWN_DAYS = "access.reject-cooldown-days";
    public static final String ALERT_WINDOW_MINUTES = "monitoring.simple-alerts.window-minutes";
    public static final String ALERT_ERROR_RATE_THRESHOLD = "monitoring.simple-alerts.error-rate-threshold";
    public static final String ALERT_MIN_REQUESTS = "monitoring.simple-alerts.min-requests";
    public static final String ALERT_DEDUP_MINUTES = "monitoring.simple-alerts.dedup-minutes";
    public static final String QUERY_SLOW_THRESHOLD_MS = "query.slow-threshold-ms";
    public static final String JT400_SLOW_THRESHOLD_MS = "jt400.slow-threshold-ms";
    public static final String AUDIT_RETENTION_DAYS = "audit.retention-days";
    public static final String ADMIN_ALLOW_PRIVILEGED_TARGET_RESET = "admin.allow-privileged-target-reset";

    private static final long CACHE_TTL_MS = 30_000L;
    /** Shorter TTL when the control database could not be read. */
    private static final long DEGRADED_TTL_MS = 5_000L;
    private static final String SELECT_ALL =
            "SELECT SETTING_KEY, SETTING_VALUE, VALUE_TYPE, DESCRIPTION, UPDATED_BY, UPDATED_AT"
                    + " FROM APP_SETTING ORDER BY SETTING_KEY";
    private static final Pattern SIMPLE_DURATION = Pattern.compile("^(\\d+)(ms|s|m|h|d)$");

    private final JdbcTemplate controlJdbcTemplate;

    private volatile Snapshot cache;

    public SettingService(@Qualifier("controlJdbcTemplate") JdbcTemplate controlJdbcTemplate) {
        this.controlJdbcTemplate = controlJdbcTemplate;
    }

    /**
     * @return every stored setting, ordered by key
     */
    public List<Setting> all() {
        return List.copyOf(snapshot().values.values());
    }

    /**
     * @return the stored setting or null when the key has no row
     */
    public Setting find(String key) {
        return key == null ? null : snapshot().values.get(key);
    }

    /** Drops the cache; the next read reloads from the control database. */
    public void invalidate() {
        cache = null;
    }

    public String getString(String key, String fallback) {
        Setting setting = find(key);
        return setting == null || setting.getValue() == null ? fallback : setting.getValue();
    }

    public int getInt(String key, int fallback) {
        String raw = raw(key);
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            warnInvalid(key, "int", fallback);
            return fallback;
        }
    }

    public long getLong(String key, long fallback) {
        String raw = raw(key);
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            warnInvalid(key, "long", fallback);
            return fallback;
        }
    }

    public double getDouble(String key, double fallback) {
        String raw = raw(key);
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException e) {
            warnInvalid(key, "double", fallback);
            return fallback;
        }
    }

    public boolean getBoolean(String key, boolean fallback) {
        String raw = raw(key);
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return parseBoolean(raw);
        } catch (IllegalArgumentException e) {
            warnInvalid(key, "boolean", fallback);
            return fallback;
        }
    }

    public Duration getDuration(String key, Duration fallback) {
        String raw = raw(key);
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return parseDuration(raw);
        } catch (IllegalArgumentException e) {
            warnInvalid(key, "duration", fallback);
            return fallback;
        }
    }

    /**
     * Parses {@code true/false}, {@code 1/0}, {@code y/n} and {@code yes/no}.
     *
     * @throws IllegalArgumentException for any other value
     */
    static boolean parseBoolean(String raw) {
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if ("true".equals(value) || "1".equals(value) || "y".equals(value) || "yes".equals(value)) {
            return true;
        }
        if ("false".equals(value) || "0".equals(value) || "n".equals(value) || "no".equals(value)) {
            return false;
        }
        throw new IllegalArgumentException("Not a boolean: " + raw);
    }

    /**
     * Parses ISO-8601 ({@code PT5M}) or a short form such as {@code 500ms},
     * {@code 30s}, {@code 5m}, {@code 2h} or {@code 1d}.
     *
     * @throws IllegalArgumentException for any other value
     */
    static Duration parseDuration(String raw) {
        String value = raw.trim();
        try {
            return Duration.parse(value);
        } catch (DateTimeParseException ignored) {
            // Try the short form below.
        }
        Matcher matcher = SIMPLE_DURATION.matcher(value.toLowerCase(Locale.ROOT));
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Not a duration: " + raw);
        }
        long amount = Long.parseLong(matcher.group(1));
        switch (matcher.group(2)) {
            case "ms":
                return Duration.ofMillis(amount);
            case "s":
                return Duration.ofSeconds(amount);
            case "m":
                return Duration.ofMinutes(amount);
            case "h":
                return Duration.ofHours(amount);
            default:
                return Duration.ofDays(amount);
        }
    }

    private String raw(String key) {
        Setting setting = find(key);
        return setting == null ? null : setting.getValue();
    }

    private void warnInvalid(String key, String type, Object fallback) {
        log.warn("Invalid {} value for setting {}; using fallback {}", type, key, fallback);
    }

    private Snapshot snapshot() {
        Snapshot cached = cache;
        if (cached != null && cached.isFresh()) {
            return cached;
        }
        synchronized (this) {
            if (cache != null && cache.isFresh()) {
                return cache;
            }
            Snapshot fresh = new Snapshot(load(), System.currentTimeMillis());
            cache = fresh;
            return fresh;
        }
    }

    private Map<String, Setting> load() {
        try {
            Map<String, Setting> values = new LinkedHashMap<>();
            for (Setting setting : controlJdbcTemplate.query(SELECT_ALL, this::mapRow)) {
                values.put(setting.getKey(), setting);
            }
            return Collections.unmodifiableMap(values);
        } catch (DataAccessException e) {
            log.warn("APP_SETTING is not readable; using configured defaults: {}",
                    e.getMostSpecificCause().getMessage());
            return Map.of();
        }
    }

    private Setting mapRow(ResultSet rs, int rowNum) throws SQLException {
        Timestamp updatedAt = rs.getTimestamp("UPDATED_AT");
        return new Setting(
                rs.getString("SETTING_KEY"),
                rs.getString("SETTING_VALUE"),
                rs.getString("VALUE_TYPE"),
                rs.getString("DESCRIPTION"),
                rs.getString("UPDATED_BY"),
                updatedAt == null ? null : updatedAt.toInstant());
    }

    /**
     * One APP_SETTING row. Immutable; exposed directly by the admin API.
     */
    public static final class Setting {

        private final String key;
        private final String value;
        private final String type;
        private final String description;
        private final String updatedBy;
        private final Instant updatedAt;

        Setting(String key, String value, String type, String description,
                String updatedBy, Instant updatedAt) {
            this.key = key;
            this.value = value;
            this.type = type;
            this.description = description;
            this.updatedBy = updatedBy;
            this.updatedAt = updatedAt;
        }

        public String getKey() {
            return key;
        }

        public String getValue() {
            return value;
        }

        public String getType() {
            return type;
        }

        public String getDescription() {
            return description;
        }

        public String getUpdatedBy() {
            return updatedBy;
        }

        public Instant getUpdatedAt() {
            return updatedAt;
        }
    }

    private static final class Snapshot {

        private final Map<String, Setting> values;
        private final long loadedAt;

        private Snapshot(Map<String, Setting> values, long loadedAt) {
            this.values = values;
            this.loadedAt = loadedAt;
        }

        private boolean isFresh() {
            // An empty snapshot usually means the control database was unavailable;
            // retry sooner so a recovered database is picked up quickly.
            long ttl = values.isEmpty() ? DEGRADED_TTL_MS : CACHE_TTL_MS;
            return System.currentTimeMillis() - loadedAt < ttl;
        }
    }
}
