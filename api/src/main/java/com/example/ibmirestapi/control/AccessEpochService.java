package com.example.ibmirestapi.control;

import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Global permission epoch.
 *
 * <p>Every change to ACCESS_GRANT or MENU increments the single ACCESS_EPOCH
 * row. User tokens carry the epoch they were issued under ({@code pepoch});
 * a request with an outdated epoch is rejected so permission changes take
 * effect immediately instead of at the next login.
 *
 * <p>The current value is cached for 10 seconds (multi-node deployments see a
 * change within that window); a local increment invalidates the cache at once.
 */
@Slf4j
@Service
public class AccessEpochService {

    private static final String ROW_ID = "GLOBAL";
    private static final long CACHE_TTL_MS = 10_000L;

    private final JdbcTemplate controlJdbcTemplate;

    private volatile long cachedEpoch = -1;
    private volatile long cachedAt;

    public AccessEpochService(JdbcTemplate controlJdbcTemplate) {
        this.controlJdbcTemplate = controlJdbcTemplate;
    }

    /**
     * @return the current epoch, 1 when the table cannot be read.
     */
    public long currentEpoch() {
        long now = System.currentTimeMillis();
        long cached = cachedEpoch;
        if (cached >= 0 && now - cachedAt < CACHE_TTL_MS) {
            return cached;
        }
        synchronized (this) {
            if (cachedEpoch >= 0 && System.currentTimeMillis() - cachedAt < CACHE_TTL_MS) {
                return cachedEpoch;
            }
            Long value = null;
            try {
                value = controlJdbcTemplate.queryForObject(
                        "SELECT EPOCH FROM ACCESS_EPOCH WHERE ID = ?", Long.class, ROW_ID);
            } catch (DataAccessException e) {
                log.debug("ACCESS_EPOCH is not readable: {}", e.getMostSpecificCause().getMessage());
            }
            cachedEpoch = value == null ? 1L : value;
            cachedAt = System.currentTimeMillis();
            return cachedEpoch;
        }
    }

    /**
     * Increments the epoch. Called inside the same control-database transaction
     * as the ACCESS_GRANT / MENU write.
     */
    public void bump() {
        try {
            int updated = controlJdbcTemplate.update(
                    "UPDATE ACCESS_EPOCH SET EPOCH = EPOCH + 1 WHERE ID = ?", ROW_ID);
            if (updated == 0) {
                controlJdbcTemplate.update(
                        "INSERT INTO ACCESS_EPOCH (ID, EPOCH) VALUES (?, 2)", ROW_ID);
            }
        } catch (DataAccessException e) {
            log.warn("Could not increment the permission epoch: {}",
                    e.getMostSpecificCause().getMessage());
        } finally {
            invalidate();
        }
    }

    public void invalidate() {
        cachedEpoch = -1;
        cachedAt = 0;
    }

    /**
     * Creates the single epoch row when the table is empty (idempotent).
     */
    public void ensureRow() {
        try {
            Long count = controlJdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM ACCESS_EPOCH", Long.class);
            if (count == null || count == 0) {
                controlJdbcTemplate.update(
                        "INSERT INTO ACCESS_EPOCH (ID, EPOCH) VALUES (?, 1)", ROW_ID);
            }
        } catch (DataAccessException e) {
            log.debug("ACCESS_EPOCH is not available yet: {}", e.getMostSpecificCause().getMessage());
        }
        invalidate();
    }
}
