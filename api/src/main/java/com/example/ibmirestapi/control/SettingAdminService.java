package com.example.ibmirestapi.control;

import com.example.ibmirestapi.audit.AuditEvent;
import com.example.ibmirestapi.audit.AuditService;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Administration of the runtime settings in {@code APP_SETTING}.
 *
 * <p>A write validates the value against the row's {@code VALUE_TYPE} (or an
 * inferred type for a new key), upserts the row, drops the
 * {@link SettingService} cache and records the old and new value in the audit
 * log. Deleting a row restores the application.yml default.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SettingAdminService {

    private static final int MAX_KEY = 100;
    private static final int MAX_VALUE = 500;
    private static final int MAX_DETAIL = 500;
    private static final int MAX_UPDATED_BY = 10;

    private final JdbcTemplate controlJdbcTemplate;
    private final SettingService settingService;
    private final AuditService auditService;

    public List<SettingService.Setting> list() {
        return settingService.all();
    }

    @Transactional("controlTransactionManager")
    public Map<String, Object> update(String key, String value, String admin) {
        String settingKey = validKey(key);
        String settingValue = validValue(value);
        Existing existing = find(settingKey);
        String type = existing != null && StringUtils.hasText(existing.type)
                ? existing.type
                : inferType(settingValue);
        validate(type, settingValue);

        Instant now = Instant.now();
        String updatedBy = updatedBy(admin);
        if (existing != null) {
            controlJdbcTemplate.update(
                    "UPDATE APP_SETTING SET SETTING_VALUE = ?, UPDATED_BY = ?, UPDATED_AT = ?"
                            + " WHERE SETTING_KEY = ?",
                    settingValue, updatedBy, Timestamp.from(now), settingKey);
        } else {
            controlJdbcTemplate.update(
                    "INSERT INTO APP_SETTING"
                            + " (SETTING_KEY, SETTING_VALUE, VALUE_TYPE, DESCRIPTION, UPDATED_BY, UPDATED_AT)"
                            + " VALUES (?,?,?,?,?,?)",
                    settingKey, settingValue, type, null, updatedBy, Timestamp.from(now));
        }
        settingService.invalidate();
        recordAudit("APP_SETTING_UPDATE", admin, settingKey,
                existing == null ? null : existing.value, settingValue);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("key", settingKey);
        result.put("value", settingValue);
        result.put("type", type);
        result.put("description", existing == null ? null : existing.description);
        result.put("updatedBy", updatedBy);
        result.put("updatedAt", now);
        return result;
    }

    @Transactional("controlTransactionManager")
    public Map<String, Object> delete(String key, String admin) {
        String settingKey = validKey(key);
        Existing existing = find(settingKey);
        if (existing == null) {
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "设置不存在: " + settingKey);
        }
        controlJdbcTemplate.update("DELETE FROM APP_SETTING WHERE SETTING_KEY = ?", settingKey);
        settingService.invalidate();
        recordAudit("APP_SETTING_DELETE", admin, settingKey, existing.value, null);
        return Map.of("key", settingKey, "deleted", true);
    }

    private Existing find(String key) {
        List<Existing> rows = controlJdbcTemplate.query(
                "SELECT SETTING_VALUE, VALUE_TYPE, DESCRIPTION FROM APP_SETTING WHERE SETTING_KEY = ?",
                (rs, rowNum) -> new Existing(
                        rs.getString("SETTING_VALUE"),
                        rs.getString("VALUE_TYPE"),
                        rs.getString("DESCRIPTION")),
                key);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void validate(String type, String value) {
        String normalized = type == null ? "string" : type.trim().toLowerCase(Locale.ROOT);
        try {
            switch (normalized) {
                case "int":
                    Integer.parseInt(value.trim());
                    break;
                case "long":
                    Long.parseLong(value.trim());
                    break;
                case "double":
                    Double.parseDouble(value.trim());
                    break;
                case "boolean":
                    SettingService.parseBoolean(value);
                    break;
                case "duration":
                    SettingService.parseDuration(value);
                    break;
                default:
                    // string (and unknown types) accept any value.
                    break;
            }
        } catch (RuntimeException e) {
            throw new ApiException(ErrorCode.INVALID_REQUEST,
                    "值的类型不匹配（" + normalized + "）: " + value);
        }
    }

    /**
     * Type for a newly created key. Booleans are only true/false; 1/0 stay
     * numeric so a typo cannot silently turn an integer into a boolean.
     */
    private String inferType(String value) {
        String trimmed = value.trim();
        if ("true".equalsIgnoreCase(trimmed) || "false".equalsIgnoreCase(trimmed)) {
            return "boolean";
        }
        if (trimmed.matches("-?\\d+")) {
            try {
                Integer.parseInt(trimmed);
                return "int";
            } catch (NumberFormatException e) {
                return "long";
            }
        }
        if (trimmed.matches("-?\\d+\\.\\d+([eE][+-]?\\d+)?")) {
            return "double";
        }
        try {
            SettingService.parseDuration(trimmed);
            return "duration";
        } catch (IllegalArgumentException ignored) {
            return "string";
        }
    }

    private String validKey(String key) {
        if (!StringUtils.hasText(key)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "key 不能为空");
        }
        String value = key.trim();
        if (value.length() > MAX_KEY) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "key 长度不能超过 " + MAX_KEY);
        }
        return value;
    }

    private String validValue(String value) {
        if (value == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "value 不能为空");
        }
        if (value.length() > MAX_VALUE) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "value 长度不能超过 " + MAX_VALUE);
        }
        return value;
    }

    private String updatedBy(String admin) {
        if (admin == null) {
            return null;
        }
        return admin.length() > MAX_UPDATED_BY ? admin.substring(0, MAX_UPDATED_BY) : admin;
    }

    private void recordAudit(String eventType, String admin, String key, String oldValue, String newValue) {
        String detail = "admin=" + safe(admin) + " key=" + key
                + " old=" + safe(oldValue) + " new=" + safe(newValue);
        AuditEvent event = new AuditEvent();
        event.setEventType(eventType);
        event.setToolName("app-setting");
        event.setDetail(detail.length() > MAX_DETAIL ? detail.substring(0, MAX_DETAIL) : detail);
        auditService.record(event);
        log.info("audit {} {}", eventType.toLowerCase(Locale.ROOT), event.getDetail());
    }

    private String safe(String value) {
        return value == null || value.isEmpty() ? "-" : value;
    }

    private static final class Existing {

        private final String value;
        private final String type;
        private final String description;

        private Existing(String value, String type, String description) {
            this.value = value;
            this.type = type;
            this.description = description;
        }
    }
}
