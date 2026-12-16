package com.example.ibmirestapi.monitoring;

import com.example.ibmirestapi.config.SimpleAlertProperties;
import com.example.ibmirestapi.control.NotificationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

/**
 * Periodically derives a 5xx error rate from AUDIT_LOG and, when it exceeds
 * the configured threshold, writes an in-app notification to every admin.
 *
 * <p>No external monitoring system is involved; repeated alerts of the same
 * kind are suppressed for {@code dedup-minutes}.
 */
@Slf4j
@Service
public class SimpleAlertService {

    static final String ALERT_TITLE = "API 错误率告警";
    static final String ALERT_LINK = "/admin/audit";

    private final SimpleAlertProperties properties;
    private final NotificationService notificationService;
    private final JdbcTemplate auditJdbcTemplate;
    private final JdbcTemplate controlJdbcTemplate;

    public SimpleAlertService(SimpleAlertProperties properties,
                              NotificationService notificationService,
                              @Qualifier("auditJdbcTemplate") JdbcTemplate auditJdbcTemplate,
                              @Qualifier("controlJdbcTemplate") JdbcTemplate controlJdbcTemplate) {
        this.properties = properties;
        this.notificationService = notificationService;
        this.auditJdbcTemplate = auditJdbcTemplate;
        this.controlJdbcTemplate = controlJdbcTemplate;
    }

    @Scheduled(fixedDelayString = "#{@simpleAlertProperties.checkInterval.toMillis()}")
    public void check() {
        if (!properties.isEnabled()) {
            return;
        }
        try {
            int windowMinutes = properties.effectiveWindowMinutes();
            double threshold = properties.effectiveErrorRateThreshold();
            int minRequests = properties.effectiveMinRequests();
            int dedupMinutes = properties.effectiveDedupMinutes();
            Timestamp since = Timestamp.from(
                    Instant.now().minus(windowMinutes, ChronoUnit.MINUTES));
            long requests = count(
                    "SELECT COUNT(*) FROM AUDIT_LOG WHERE EVENT_TIME >= ? AND STATUS IS NOT NULL", since);
            long errors = count(
                    "SELECT COUNT(*) FROM AUDIT_LOG WHERE EVENT_TIME >= ? AND STATUS >= 500", since);

            if (!SimpleAlertEvaluator.shouldAlert(requests, errors, minRequests, threshold)) {
                return;
            }
            if (recentlyAlerted(dedupMinutes)) {
                log.debug("Suppressing duplicate '{}' alert", ALERT_TITLE);
                return;
            }
            notifyAdmins(requests, errors, windowMinutes, threshold);
        } catch (DataAccessException e) {
            log.warn("Simple alert check failed: {}", e.getMostSpecificCause().getMessage());
        }
    }

    private long count(String sql, Timestamp since) {
        Long value = auditJdbcTemplate.queryForObject(sql, Long.class, since);
        return value == null ? 0 : value;
    }

    private boolean recentlyAlerted(int dedupMinutes) {
        Timestamp last = controlJdbcTemplate.queryForObject(
                "SELECT MAX(CREATED_AT) FROM NOTIFICATION WHERE TITLE = ?",
                Timestamp.class, ALERT_TITLE);
        return last != null && last.toInstant().isAfter(
                Instant.now().minus(dedupMinutes, ChronoUnit.MINUTES));
    }

    private void notifyAdmins(long requests, long errors, int windowMinutes, double threshold) {
        List<String> admins = controlJdbcTemplate.queryForList(
                "SELECT DISTINCT SUBJECT_ID FROM ACCESS_GRANT"
                        + " WHERE SUBJECT_TYPE = 'USER' AND CAP = 'USE'"
                        + " AND MENU_KEY = '*' AND STATUS = 'ACTIVE'",
                String.class);
        if (admins.isEmpty()) {
            log.warn("'{}' alert triggered but no active admin user was found", ALERT_TITLE);
            return;
        }

        double rate = SimpleAlertEvaluator.errorRate(requests, errors);
        String content = String.format(Locale.ROOT,
                "最近 %d 分钟：请求 %d 次，5xx %d 次，错误率 %.2f%%（阈值 %.2f%%)。请查看审计日志。",
                windowMinutes, requests, errors,
                rate * 100, threshold * 100);
        for (String admin : admins) {
            notificationService.notifyUser(admin, ALERT_TITLE, content, ALERT_LINK);
        }
        log.warn("'{}' sent to {} admin(s): {}", ALERT_TITLE, admins.size(), content);
    }
}
