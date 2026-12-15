package com.example.ibmirestapi.control;

import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Per-user key/value preferences (theme, language, page size, ...).
 * Every operation is scoped to the logged-in user.
 */
@Service
@RequiredArgsConstructor
public class UserPreferenceService {

    private static final int MAX_KEY = 80;
    private static final int MAX_VALUE = 1000;

    private final JdbcTemplate controlJdbcTemplate;

    public Map<String, String> get(String username) {
        Map<String, String> result = new LinkedHashMap<>();
        controlJdbcTemplate.query(
                "SELECT PREF_KEY, PREF_VALUE FROM USER_PREFERENCE WHERE USERNAME = ? ORDER BY PREF_KEY",
                rs -> {
                    result.put(rs.getString("PREF_KEY"), rs.getString("PREF_VALUE"));
                },
                user(username));
        return result;
    }

    /**
     * Upserts the given keys. A {@code null} value deletes the preference.
     */
    @Transactional("controlTransactionManager")
    public Map<String, String> put(String username, Map<String, String> preferences) {
        if (preferences == null || preferences.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "偏好设置不能为空");
        }
        String user = user(username);
        Timestamp now = Timestamp.from(Instant.now());

        for (Map.Entry<String, String> entry : preferences.entrySet()) {
            String key = entry.getKey();
            if (!StringUtils.hasText(key)) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, "偏好键不能为空");
            }
            if (key.length() > MAX_KEY) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, "偏好键长度不能超过 " + MAX_KEY);
            }
            String value = entry.getValue();
            if (value == null) {
                controlJdbcTemplate.update(
                        "DELETE FROM USER_PREFERENCE WHERE USERNAME = ? AND PREF_KEY = ?", user, key);
                continue;
            }
            if (value.length() > MAX_VALUE) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, "偏好值长度不能超过 " + MAX_VALUE);
            }
            int updated = controlJdbcTemplate.update(
                    "UPDATE USER_PREFERENCE SET PREF_VALUE = ?, UPDATED_AT = ? WHERE USERNAME = ? AND PREF_KEY = ?",
                    value, now, user, key);
            if (updated == 0) {
                controlJdbcTemplate.update(
                        "INSERT INTO USER_PREFERENCE (USERNAME, PREF_KEY, PREF_VALUE, UPDATED_AT)"
                                + " VALUES (?,?,?,?)",
                        user, key, value, now);
            }
        }
        return get(user);
    }

    private String user(String username) {
        if (!StringUtils.hasText(username)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "username is required");
        }
        return username.trim().toUpperCase();
    }
}
