package com.example.ibmirestapi.audit;

import com.example.ibmirestapi.config.AuditProperties;
import com.example.ibmirestapi.config.QueryProperties;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.annotation.PostConstruct;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

@Slf4j
@Service
public class AuditService {

    private static final String TABLE = "AUDIT_LOG";
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_EXPORT_ROWS = 10000;
    private static final String COLUMNS = "ID, EVENT_TIME, EVENT_TYPE, CLIENT_ID, SERVER_ID,"
            + " METHOD, URI, STATUS, TRACE_ID, TOOL_NAME, DETAIL, DURATION_MS";

    private final JdbcTemplate auditJdbcTemplate;
    private final AuditProperties auditProperties;
    private final QueryProperties queryProperties;

    public AuditService(@Qualifier("auditJdbcTemplate") JdbcTemplate auditJdbcTemplate,
                        AuditProperties auditProperties,
                        QueryProperties queryProperties) {
        this.auditJdbcTemplate = auditJdbcTemplate;
        this.auditProperties = auditProperties;
        this.queryProperties = queryProperties;
    }

    @PostConstruct
    public void init() {
        if (!auditProperties.isEnabled()) {
            return;
        }
        try {
            Boolean exists = auditJdbcTemplate.execute((ConnectionCallback<Boolean>) connection -> {
                try (ResultSet rs = connection.getMetaData()
                        .getTables(connection.getCatalog(), null, TABLE, null)) {
                    return rs.next();
                }
            });
            if (!Boolean.TRUE.equals(exists)) {
                auditJdbcTemplate.execute("CREATE TABLE " + TABLE + " ("
                        + "ID VARCHAR(36) NOT NULL PRIMARY KEY,"
                        + "EVENT_TIME TIMESTAMP NOT NULL,"
                        + "EVENT_TYPE VARCHAR(40) NOT NULL,"
                        + "CLIENT_ID VARCHAR(80),"
                        + "SERVER_ID VARCHAR(20),"
                        + "METHOD VARCHAR(10),"
                        + "URI VARCHAR(255),"
                        + "STATUS INT,"
                        + "TRACE_ID VARCHAR(64),"
                        + "TOOL_NAME VARCHAR(40),"
                        + "DETAIL VARCHAR(500),"
                        + "DURATION_MS BIGINT)");
                log.info("Created audit table {}", TABLE);
            }
            ensureColumn("TOOL_NAME", "VARCHAR(40)");
            ensureIndexes();
            cleanupExpired();
        } catch (DataAccessException e) {
            log.warn("Audit storage is not available: {}", e.getMostSpecificCause().getMessage());
        }
    }

    /**
     * Adds a column to an audit table created by an older release. The column
     * is only added when the catalog says it is missing, so this is safe on
     * every startup (Db2 for i has no ADD COLUMN IF NOT EXISTS).
     */
    private void ensureColumn(String name, String definition) {
        Boolean exists = auditJdbcTemplate.execute((ConnectionCallback<Boolean>) connection -> {
            try (ResultSet rs = connection.getMetaData()
                    .getColumns(connection.getCatalog(), null, TABLE, name)) {
                return rs.next();
            }
        });
        if (!Boolean.TRUE.equals(exists)) {
            auditJdbcTemplate.execute("ALTER TABLE " + TABLE + " ADD COLUMN " + name + " " + definition);
            log.info("Added column {} to {}", name, TABLE);
        }
    }

    /**
     * Creates the admin-console query indexes; existing indexes fail and are
     * ignored, so this is safe on every startup.
     */
    private void ensureIndexes() {
        createIndex("IDX_AUDIT_LOG_EVENT_TIME", "AUDIT_LOG (EVENT_TIME)");
        createIndex("IDX_AUDIT_LOG_CLIENT", "AUDIT_LOG (CLIENT_ID)");
    }

    private void createIndex(String name, String target) {
        try {
            auditJdbcTemplate.execute("CREATE INDEX " + name + " ON " + target);
        } catch (DataAccessException e) {
            // Already exists (or the store does not support it): nothing to do.
        }
    }

    public void record(AuditEvent event) {
        if (!auditProperties.isEnabled()) {
            return;
        }
        try {
            auditJdbcTemplate.update(
                    "INSERT INTO " + TABLE
                            + " (ID, EVENT_TIME, EVENT_TYPE, CLIENT_ID, SERVER_ID, METHOD, URI, STATUS,"
                            + " TRACE_ID, TOOL_NAME, DETAIL, DURATION_MS)"
                            + " VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                    UUID.randomUUID().toString(),
                    Timestamp.from(event.getEventTime()),
                    event.getEventType(),
                    event.getClientId(),
                    event.getServerId(),
                    event.getMethod(),
                    event.getUri(),
                    event.getStatus(),
                    event.getTraceId(),
                    event.getToolName(),
                    event.getDetail(),
                    event.getDurationMs());
        } catch (DataAccessException e) {
            log.warn("Failed to persist audit event: {}", e.getMostSpecificCause().getMessage());
        }
    }

    public Map<String, Object> query(String client, String server, Integer status, String traceId,
                                     int page, int size) {
        Filter filter = filter(client, server, status, traceId);

        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        long offset = (long) safePage * safeSize;

        return timedQuery(() -> {
            Long total = auditJdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM " + TABLE + filter.where, Long.class, filter.args.toArray());
            List<Map<String, Object>> rows = auditJdbcTemplate.queryForList(
                    "SELECT " + COLUMNS + " FROM " + TABLE + filter.where
                            + " ORDER BY EVENT_TIME DESC OFFSET " + offset
                            + " ROWS FETCH NEXT " + safeSize + " ROWS ONLY",
                    filter.args.toArray());

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("content", rows);
            result.put("page", safePage);
            result.put("size", safeSize);
            result.put("totalElements", total == null ? 0 : total);
            return result;
        });
    }

    /**
     * Same filters as {@link #query}, but returns a flat, capped (10000 rows)
     * result set for CSV export, together with the total and truncation flag.
     */
    public ExportResult export(String client, String server, Integer status, String traceId) {
        Filter filter = filter(client, server, status, traceId);
        return timedQuery(() -> {
            Long total = auditJdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM " + TABLE + filter.where, Long.class, filter.args.toArray());
            List<Map<String, Object>> rows = auditJdbcTemplate.queryForList(
                    "SELECT " + COLUMNS + " FROM " + TABLE + filter.where
                            + " ORDER BY EVENT_TIME DESC"
                            + " OFFSET 0 ROWS FETCH NEXT " + (MAX_EXPORT_ROWS + 1) + " ROWS ONLY",
                    filter.args.toArray());
            boolean truncated = rows.size() > MAX_EXPORT_ROWS;
            List<Map<String, Object>> capped = truncated
                    ? new ArrayList<>(rows.subList(0, MAX_EXPORT_ROWS)) : rows;
            return new ExportResult(capped, total == null ? 0 : total, truncated);
        });
    }

    /**
     * All audit events of one trace id, oldest first, so a request can be
     * followed across services in the admin console.
     */
    public List<Map<String, Object>> trace(String traceId) {
        if (!StringUtils.hasText(traceId)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "traceId is required");
        }
        return timedQuery(() -> auditJdbcTemplate.queryForList(
                "SELECT " + COLUMNS + " FROM " + TABLE
                        + " WHERE TRACE_ID = ? ORDER BY EVENT_TIME ASC",
                traceId));
    }

    /**
     * Runs a read query and logs a SLOW QUERY warning when it exceeds
     * {@code app.query.slow-threshold-ms}. Only the table name and timings are
     * logged, never filter values or result rows.
     */
    private <T> T timedQuery(Supplier<T> action) {
        long startNanos = System.nanoTime();
        try {
            return action.get();
        } finally {
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000;
            long thresholdMs = queryProperties.effectiveSlowThresholdMs();
            if (thresholdMs > 0 && durationMs > thresholdMs) {
                log.warn("SLOW QUERY table={} durationMs={} thresholdMs={}",
                        TABLE, durationMs, thresholdMs);
            }
        }
    }

    /**
     * Deletes audit rows older than {@code app.audit.retention-days}.
     * A retention of 0 disables cleanup.
     */
    @Scheduled(cron = "${app.audit.cleanup-cron:0 30 2 * * *}")
    public int cleanupExpired() {
        int retentionDays = auditProperties.effectiveRetentionDays();
        if (!auditProperties.isEnabled() || retentionDays <= 0) {
            return 0;
        }
        Timestamp cutoff = Timestamp.valueOf(LocalDateTime.now().minusDays(retentionDays));
        try {
            int deleted = auditJdbcTemplate.update(
                    "DELETE FROM " + TABLE + " WHERE EVENT_TIME < ?", cutoff);
            if (deleted > 0) {
                log.info("Deleted {} audit rows older than {} days", deleted, retentionDays);
            }
            return deleted;
        } catch (DataAccessException e) {
            log.warn("Audit cleanup failed: {}", e.getMostSpecificCause().getMessage());
            return 0;
        }
    }

    private Filter filter(String client, String server, Integer status, String traceId) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (StringUtils.hasText(client)) {
            where.append(" AND CLIENT_ID = ?");
            args.add(client);
        }
        if (StringUtils.hasText(server)) {
            where.append(" AND SERVER_ID = ?");
            args.add(server);
        }
        if (status != null) {
            where.append(" AND STATUS = ?");
            args.add(status);
        }
        if (StringUtils.hasText(traceId)) {
            where.append(" AND TRACE_ID = ?");
            args.add(traceId);
        }
        return new Filter(where.toString(), args);
    }

    private static final class Filter {
        private final String where;
        private final List<Object> args;

        private Filter(String where, List<Object> args) {
            this.where = where;
            this.args = args;
        }
    }

    public static final class ExportResult {
        private final List<Map<String, Object>> rows;
        private final long total;
        private final boolean truncated;

        public ExportResult(List<Map<String, Object>> rows, long total, boolean truncated) {
            this.rows = rows;
            this.total = total;
            this.truncated = truncated;
        }

        public List<Map<String, Object>> getRows() {
            return rows;
        }

        public long getTotal() {
            return total;
        }

        public boolean isTruncated() {
            return truncated;
        }
    }
}
