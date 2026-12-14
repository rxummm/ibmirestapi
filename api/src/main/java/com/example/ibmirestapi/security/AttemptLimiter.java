package com.example.ibmirestapi.security;

import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sliding-window limiter for failed login/password attempts.
 *
 * <p>Attempts are shared through the {@code LOGIN_ATTEMPT} table in the control
 * database so several API nodes enforce the same limit (5 failures per subject
 * in 5 minutes). When the table is unavailable (control database down, schema
 * not migrated yet) the limiter transparently falls back to the in-memory
 * implementation.
 */
@Slf4j
@Component
public class AttemptLimiter {

    private static final int MAX_FAILURES = 5;
    private static final Duration WINDOW = Duration.ofMinutes(5);
    private static final int MAX_SUBJECT = 120;

    private final JdbcTemplate controlJdbcTemplate;
    private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();

    public AttemptLimiter(@Nullable JdbcTemplate controlJdbcTemplate) {
        this.controlJdbcTemplate = controlJdbcTemplate;
    }

    public void check(String key) {
        String subject = subject(key);
        if (!checkShared(subject)) {
            checkMemory(failures.get(subject));
        }
    }

    public void recordFailure(String key) {
        String subject = subject(key);
        recordMemory(subject);
        recordShared(subject);
    }

    public void reset(String key) {
        String subject = subject(key);
        failures.remove(subject);
        if (controlJdbcTemplate == null) {
            return;
        }
        try {
            controlJdbcTemplate.update("DELETE FROM LOGIN_ATTEMPT WHERE SUBJECT = ?", subject);
        } catch (DataAccessException e) {
            log.debug("Shared attempt store unavailable on reset: {}", e.getMostSpecificCause().getMessage());
        }
    }

    /**
     * @return true when the shared store answered (so the memory fallback is not needed)
     */
    private boolean checkShared(String subject) {
        if (controlJdbcTemplate == null) {
            return false;
        }
        try {
            Integer count = controlJdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM LOGIN_ATTEMPT WHERE SUBJECT = ? AND ATTEMPT_TIME >= ?",
                    Integer.class, subject, Timestamp.from(Instant.now().minus(WINDOW)));
            if (count != null && count >= MAX_FAILURES) {
                throw new ApiException(ErrorCode.TOO_MANY_ATTEMPTS, "失败次数过多，请稍后再试");
            }
            return true;
        } catch (DataAccessException e) {
            log.debug("Shared attempt store unavailable, using memory fallback: {}",
                    e.getMostSpecificCause().getMessage());
            return false;
        }
    }

    private void recordShared(String subject) {
        if (controlJdbcTemplate == null) {
            return;
        }
        try {
            Instant now = Instant.now();
            controlJdbcTemplate.update(
                    "INSERT INTO LOGIN_ATTEMPT (ID, SUBJECT, ATTEMPT_TIME) VALUES (?,?,?)",
                    UUID.randomUUID().toString(), subject, Timestamp.from(now));
            controlJdbcTemplate.update("DELETE FROM LOGIN_ATTEMPT WHERE SUBJECT = ? AND ATTEMPT_TIME < ?",
                    subject, Timestamp.from(now.minus(WINDOW)));
        } catch (DataAccessException e) {
            log.debug("Shared attempt store unavailable on record: {}", e.getMostSpecificCause().getMessage());
        }
    }

    private void checkMemory(Deque<Instant> attempts) {
        if (attempts == null) {
            return;
        }
        synchronized (attempts) {
            prune(attempts);
            if (attempts.size() >= MAX_FAILURES) {
                throw new ApiException(ErrorCode.TOO_MANY_ATTEMPTS, "失败次数过多，请稍后再试");
            }
        }
    }

    private void recordMemory(String subject) {
        Deque<Instant> attempts = failures.computeIfAbsent(subject, k -> new ArrayDeque<>());
        synchronized (attempts) {
            prune(attempts);
            attempts.addLast(Instant.now());
        }
    }

    private void prune(Deque<Instant> attempts) {
        Instant cutoff = Instant.now().minus(WINDOW);
        while (!attempts.isEmpty() && attempts.peekFirst().isBefore(cutoff)) {
            attempts.removeFirst();
        }
    }

    private String subject(String key) {
        String value = key == null ? "unknown" : key;
        return value.length() <= MAX_SUBJECT ? value : value.substring(0, MAX_SUBJECT);
    }
}
