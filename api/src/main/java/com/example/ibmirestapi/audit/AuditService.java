package com.example.ibmirestapi.audit;

import com.example.ibmirestapi.config.AuditProperties;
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

@Slf4j
@Service
public class AuditService {

    private static final String TABLE = "AUDIT_LOG";
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_EXPORT_ROWS = 10000;
    private static final String COLUMNS = "ID, EVENT_TIME, EVENT_TYPE, CLIENT_ID, SERVER_ID,"
            + " METHOD, URI, STATUS, TRACE_ID, DETAIL, DURATION_MS";

    private final JdbcTemplate auditJdbcTemplate;
    private final AuditProperties auditProperties;

    public AuditService(@Qualifier("auditJdbcTemplate") JdbcTemplate auditJdbcTemplate,
                        AuditProperties auditProperties) {
        this.auditJdbcTemplate = auditJdbcTemplate;
        this.auditProperties = auditProperties;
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
                        + "DETAIL VARCHAR(500),"
                        + "DURATION_MS BIGINT)");
                log.info("Created audit table {}", TABLE);
            }
            cleanupExpired();
        } catch (DataAccessException e) {
            log.warn("Audit storage is not available: {}", e.getMostSpecificCause().getMessage());
        }
    }

    public void record(AuditEvent event) {
        if (!auditProperties.isEnabled()) {
            return;
        }
        try {
            auditJdbcTemplate.update(
                    "INSERT INTO " + TABLE
                            + " (ID, EVENT_TIME, EVENT_TYPE, CLIENT_ID, SERVER_ID, METHOD, URI, STATUS, TRACE_ID, DETAIL, DURATION_MS)"
                            + " VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                    UUID.randomUUID().toString(),
                    Timestamp.from(event.getEventTime()),
                    event.getEventType(),
                    event.getClientId(),
                    event.getServerId(),
                    event.getMethod(),
                    event.getUri(),
                    event.getStatus(),
                    event.getTraceId(),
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
    }

    /**
     * Same filters as {@link #query}, but returns a flat, capped (10000 rows)
     * result set for CSV export, together with the total and truncation flag.
     */
    public ExportResult export(String client, String server, Integer status, String traceId) {
        Filter filter = filter(client, server, status, traceId);
        Long total = auditJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + TABLE + filter.where, Long.class, filter.args.toArray());
        List<Map<String, Object>> rows = auditJdbcTemplate.queryForList(
                "SELECT " + COLUMNS + " FROM " + TABLE + filter.where
                        + " ORDER BY EVENT_TIME DESC"
                        + " OFFSET 0 ROWS FETCH NEXT " + (MAX_EXPORT_ROWS + 1) + " ROWS ONLY",
                filter.args.toArray());
        boolean truncated = rows.size() > MAX_EXPORT_ROWS;
        if (truncated) {
            rows = new ArrayList<>(rows.subList(0, MAX_EXPORT_ROWS));
        }
        return new ExportResult(rows, total == null ? 0 : total, truncated);
    }

    /**
     * Deletes audit rows older than {@code app.audit.retention-days}.
     * A retention of 0 disables cleanup.
     */
    @Scheduled(cron = "${app.audit.cleanup-cron:0 30 2 * * *}")
    public int cleanupExpired() {
        int retentionDays = auditProperties.getRetentionDays();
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
