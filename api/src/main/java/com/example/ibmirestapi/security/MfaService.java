package com.example.ibmirestapi.security;

import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * TOTP second factor for user logins, stored in USER_MFA.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MfaService {

    private static final String ISSUER = "ibmirestapi";

    private final JdbcTemplate controlJdbcTemplate;
    private final TotpService totpService;

    /**
     * Creates (or regenerates) a secret for the user. MFA stays disabled
     * until the user proves possession with {@link #verify}.
     */
    public Map<String, Object> enroll(String username) {
        String user = user(username);
        String secret = totpService.generateSecret();
        Timestamp now = Timestamp.from(Instant.now());

        int updated = controlJdbcTemplate.update(
                "UPDATE USER_MFA SET SECRET = ?, ENABLED = 'N', CREATED_AT = ? WHERE USERNAME = ?",
                secret, now, user);
        if (updated == 0) {
            controlJdbcTemplate.update(
                    "INSERT INTO USER_MFA (USERNAME, SECRET, ENABLED, CREATED_AT) VALUES (?,?,?,?)",
                    user, secret, "N", now);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("secret", secret);
        result.put("otpauthUrl", totpService.otpauthUrl(ISSUER, user, secret));
        return result;
    }

    public void verify(String username, String code) {
        String user = user(username);
        String secret = requireSecret(user);
        if (!totpService.verify(secret, code, Instant.now().getEpochSecond())) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "验证码不正确");
        }
        controlJdbcTemplate.update("UPDATE USER_MFA SET ENABLED = 'Y' WHERE USERNAME = ?", user);
        log.info("audit mfa-enabled user={}", user);
    }

    public void disable(String username, String code) {
        String user = user(username);
        String secret = requireSecret(user);
        if (!totpService.verify(secret, code, Instant.now().getEpochSecond())) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "验证码不正确");
        }
        controlJdbcTemplate.update("DELETE FROM USER_MFA WHERE USERNAME = ?", user);
        log.info("audit mfa-disabled user={}", user);
    }

    public boolean isEnabled(String username) {
        try {
            List<String> rows = controlJdbcTemplate.queryForList(
                    "SELECT ENABLED FROM USER_MFA WHERE USERNAME = ?", String.class, user(username));
            return !rows.isEmpty() && "Y".equalsIgnoreCase(rows.get(0));
        } catch (DataAccessException e) {
            return false;
        }
    }

    public boolean verifyCode(String username, String code) {
        try {
            List<String> secrets = controlJdbcTemplate.queryForList(
                    "SELECT SECRET FROM USER_MFA WHERE USERNAME = ? AND ENABLED = 'Y'",
                    String.class, user(username));
            return !secrets.isEmpty()
                    && totpService.verify(secrets.get(0), code, Instant.now().getEpochSecond());
        } catch (DataAccessException e) {
            return false;
        }
    }

    private String requireSecret(String user) {
        List<String> secrets = controlJdbcTemplate.queryForList(
                "SELECT SECRET FROM USER_MFA WHERE USERNAME = ?", String.class, user);
        if (secrets.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "尚未注册 MFA");
        }
        return secrets.get(0);
    }

    private String user(String username) {
        if (!StringUtils.hasText(username)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "username is required");
        }
        return username.trim().toUpperCase();
    }
}
