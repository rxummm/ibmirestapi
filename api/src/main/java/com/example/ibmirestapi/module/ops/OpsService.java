package com.example.ibmirestapi.module.ops;

import com.example.ibmirestapi.config.QueryProperties;
import com.example.ibmirestapi.config.ServerContext;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ColumnMapRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Read-only IBM i operations queries against QSYS2 SQL services.
 *
 * <p>Every statement is executed through the request-scoped routing data
 * source, so a query always runs on the server selected by {@code serverId}.
 * Filter values and job identifiers are bound as JDBC parameters; only fixed
 * column lists and constant conditions are part of the SQL text.
 */
@Slf4j
@Service
public class OpsService {

    private static final long MAX_PAGE_SIZE = 100;

    private static final String JOB_COLUMNS =
            "JOB_NUMBER, AUTHORIZATION_NAME AS USER_NAME, JOB_NAME, JOB_TYPE, JOB_STATUS, "
                    + "SUBSYSTEM, CPU_TIME, WAIT_TIME, ELAPSED_TIME";

    private static final String JOB_DETAIL_COLUMNS = JOB_COLUMNS
            + ", \"CURRENT_USER\", FUNCTION_TYPE, FUNCTION_USAGE, OUTPUT_QUEUE_LIBRARY_NAME, "
            + "OUTPUT_QUEUE_NAME, THREAD_COUNT, MEMORY_POOL, ENTRY_TIMESTAMP";

    private static final String JOB_LOG_COLUMNS =
            "ORDINAL_POSITION AS SEQUENCE, MESSAGE_ID, MESSAGE_TYPE, SEVERITY, "
                    + "MESSAGE_TEXT, MESSAGE_TIMESTAMP";

    private static final String MESSAGE_COLUMNS =
            "MESSAGE_QUEUE_NAME, MESSAGE_QUEUE_LIBRARY, MESSAGE_ID, MESSAGE_TYPE, SEVERITY, "
                    + "MESSAGE_TEXT, FROM_USER, MESSAGE_TIMESTAMP";

    private static final String JOBLOG_FILTER =
            " WHERE JOB_NUMBER = ? AND UPPER(JOB_USER) = UPPER(?) AND UPPER(JOB_NAME) = UPPER(?)";

    private final JdbcTemplate jdbc;
    private final QueryProperties queryProperties;

    public OpsService(DataSource dataSource, QueryProperties queryProperties) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.queryProperties = queryProperties;
    }

    // ---- Jobs ----

    public Map<String, Object> jobs(String jobUser, String status, long page, long size) {
        List<Object> params = new ArrayList<>();
        String where = jobFilter(jobUser, status, params);
        return page("QSYS2.ACTIVE_JOB_INFO",
                "SELECT " + JOB_COLUMNS + " FROM QSYS2.ACTIVE_JOB_INFO" + where
                        + " ORDER BY JOB_NUMBER OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",
                "SELECT COUNT(*) FROM QSYS2.ACTIVE_JOB_INFO" + where,
                params, page, size);
    }

    public Map<String, Object> job(String jobNumber, String jobUser, String jobName) {
        List<Map<String, Object>> rows = list("QSYS2.ACTIVE_JOB_INFO",
                "SELECT " + JOB_DETAIL_COLUMNS + " FROM QSYS2.ACTIVE_JOB_INFO"
                        + " WHERE JOB_NUMBER = ? AND UPPER(AUTHORIZATION_NAME) = UPPER(?)"
                        + " AND UPPER(JOB_NAME) = UPPER(?)",
                params(jobNumber, jobUser, jobName));
        if (rows.isEmpty()) {
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND,
                    "Job not found: " + jobNumber + "/" + jobUser + "/" + jobName);
        }
        return rows.get(0);
    }

    public Map<String, Object> jobLog(String jobNumber, String jobUser, String jobName,
                                      long page, long size) {
        return page("QSYS2.JOBLOG_INFO",
                "SELECT " + JOB_LOG_COLUMNS + " FROM QSYS2.JOBLOG_INFO" + JOBLOG_FILTER
                        + " ORDER BY ORDINAL_POSITION OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",
                "SELECT COUNT(*) FROM QSYS2.JOBLOG_INFO" + JOBLOG_FILTER,
                params(jobNumber, jobUser, jobName), page, size);
    }

    // ---- Messages ----

    public List<Map<String, Object>> messageQueues() {
        return list("QSYS2.MESSAGE_QUEUE_INFO",
                "SELECT MESSAGE_QUEUE_NAME, MESSAGE_QUEUE_LIBRARY, MESSAGE_QUEUE_TYPE, MESSAGE_COUNT"
                        + " FROM QSYS2.MESSAGE_QUEUE_INFO"
                        + " ORDER BY MESSAGE_QUEUE_LIBRARY, MESSAGE_QUEUE_NAME",
                params());
    }

    public Map<String, Object> messages(String queue, Integer severity, long page, long size) {
        List<Object> params = new ArrayList<>();
        List<String> conditions = new ArrayList<>();
        if (StringUtils.hasText(queue)) {
            conditions.add("UPPER(MESSAGE_QUEUE_NAME) = UPPER(?)");
            params.add(queue.trim());
        }
        if (severity != null) {
            conditions.add("SEVERITY >= ?");
            params.add(severity);
        }
        String where = conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);
        return page("QSYS2.MESSAGE_QUEUE_MESSAGE_INFO",
                "SELECT " + MESSAGE_COLUMNS + " FROM QSYS2.MESSAGE_QUEUE_MESSAGE_INFO" + where
                        + " ORDER BY MESSAGE_TIMESTAMP DESC OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",
                "SELECT COUNT(*) FROM QSYS2.MESSAGE_QUEUE_MESSAGE_INFO" + where,
                params, page, size);
    }

    // ---- Performance ----

    public Map<String, Object> performance() {
        List<Map<String, Object>> system = list("QSYS2.SYSTEM_STATUS_INFO",
                "SELECT CURRENT_SYSTEM_NAME, OS_VERSION, CONFIGURED_CPUS, CPU_UTILIZATION_PERCENT,"
                        + " TOTAL_JOBS_IN_SYSTEM, ACTIVE_JOBS_IN_SYSTEM, SYSTEM_ASP_USED"
                        + " FROM QSYS2.SYSTEM_STATUS_INFO",
                params());
        List<Map<String, Object>> pools = list("QSYS2.MEMORY_POOL_INFO",
                "SELECT POOL_ID, POOL_NAME, CURRENT_SIZE, DEFINED_SIZE, RESERVED_SIZE,"
                        + " CURRENT_THREADS, MAXIMUM_ACTIVE_THREADS"
                        + " FROM QSYS2.MEMORY_POOL_INFO ORDER BY POOL_ID",
                params());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("system", system.isEmpty() ? new LinkedHashMap<String, Object>() : system.get(0));
        result.put("memoryPools", pools);
        return result;
    }

    // ---- Storage ----

    public List<Map<String, Object>> aspInfo() {
        return list("QSYS2.ASP_INFO",
                "SELECT ASP_NUMBER, ASP_NAME, ASP_STATE, TOTAL_CAPACITY, TOTAL_USED, DISK_UNITS, MIRRORED"
                        + " FROM QSYS2.ASP_INFO ORDER BY ASP_NUMBER",
                params());
    }

    public List<Map<String, Object>> tempStorage() {
        return list("QSYS2.SYSTMPSTG",
                "SELECT JOB_NAME, JOB_USER, JOB_NUMBER, CURRENT_TEMPORARY_STORAGE, PEAK_TEMPORARY_STORAGE"
                        + " FROM QSYS2.SYSTMPSTG ORDER BY CURRENT_TEMPORARY_STORAGE DESC",
                params());
    }

    // ---- Users and work management ----

    public List<Map<String, Object>> users() {
        return list("QSYS2.USER_INFO",
                "SELECT AUTHORIZATION_NAME, STATUS, USER_CLASS_NAME, TEXT_DESCRIPTION, PREVIOUS_SIGNON,"
                        + " SPECIAL_AUTHORITIES, GROUP_PROFILE_NAME, SUPPLEMENTAL_GROUP_LIST,"
                        + " DAYS_UNTIL_PASSWORD_EXPIRES"
                        + " FROM QSYS2.USER_INFO ORDER BY AUTHORIZATION_NAME",
                params());
    }

    public List<Map<String, Object>> subsystems() {
        return list("QSYS2.SUBSYSTEM_INFO",
                "SELECT SUBSYSTEM_NAME, SUBSYSTEM_LIBRARY_NAME, SUBSYSTEM_STATUS, ACTIVE_JOBS,"
                        + " MAXIMUM_ACTIVE_JOBS, POOL_ID"
                        + " FROM QSYS2.SUBSYSTEM_INFO ORDER BY SUBSYSTEM_NAME",
                params());
    }

    public List<Map<String, Object>> jobQueues() {
        return list("QSYS2.JOB_QUEUE_INFO",
                "SELECT JOB_QUEUE_NAME, JOB_QUEUE_LIBRARY, JOB_QUEUE_STATUS, NUMBER_OF_JOBS,"
                        + " MAXIMUM_ACTIVE_JOBS, SUBSYSTEM_NAME"
                        + " FROM QSYS2.JOB_QUEUE_INFO ORDER BY JOB_QUEUE_LIBRARY, JOB_QUEUE_NAME",
                params());
    }

    // ---- helpers ----

    private String jobFilter(String jobUser, String status, List<Object> params) {
        List<String> conditions = new ArrayList<>();
        if (StringUtils.hasText(jobUser)) {
            conditions.add("UPPER(AUTHORIZATION_NAME) = UPPER(?)");
            params.add(jobUser.trim());
        }
        if (StringUtils.hasText(status)) {
            conditions.add("UPPER(JOB_STATUS) = UPPER(?)");
            params.add(status.trim());
        }
        return conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);
    }

    private Map<String, Object> page(String object, String selectSql, String countSql,
                                     List<Object> params, long page, long size) {
        long safePage = Math.max(page, 0);
        long safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        long offset = safePage * safeSize;
        Object[] filterValues = params.toArray();

        Long count = timed(object, () -> jdbc.queryForObject(countSql, Long.class, filterValues));
        long total = count == null ? 0 : count;

        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(offset);
        pageParams.add(safeSize);
        List<Map<String, Object>> rows = timed(object,
                () -> jdbc.query(selectSql, new ColumnMapRowMapper(), pageParams.toArray()));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("content", rows);
        result.put("page", safePage);
        result.put("size", safeSize);
        result.put("totalElements", total);
        return result;
    }

    private List<Map<String, Object>> list(String object, String sql, List<Object> params) {
        return timed(object, () -> jdbc.query(sql, new ColumnMapRowMapper(), params.toArray()));
    }

    private static List<Object> params(Object... values) {
        return new ArrayList<>(Arrays.asList(values));
    }

    /**
     * Runs one query, maps IBM i access failures to IBM_I_ERROR and logs a
     * SLOW QUERY warning when it exceeds the configured threshold. The SQL text
     * is never part of the API error message.
     */
    private <T> T timed(String object, Supplier<T> query) {
        long startNanos = System.nanoTime();
        try {
            return query.get();
        } catch (DataAccessException e) {
            log.error("IBM i operations query failed on {}", object, e);
            throw new ApiException(ErrorCode.IBM_I_ERROR, "IBM i operations query failed");
        } finally {
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000;
            long thresholdMs = queryProperties.effectiveSlowThresholdMs();
            if (thresholdMs > 0 && durationMs > thresholdMs) {
                log.warn("SLOW QUERY server={} object={} durationMs={} thresholdMs={}",
                        ServerContext.get(), object, durationMs, thresholdMs);
            }
        }
    }
}
