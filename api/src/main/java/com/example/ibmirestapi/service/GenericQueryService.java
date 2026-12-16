package com.example.ibmirestapi.service;

import com.example.ibmirestapi.config.QueryProperties;
import com.example.ibmirestapi.config.ServerProperties;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.web.PageResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.sql.ResultSetMetaData;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
public class GenericQueryService {

    private static final long MAX_PAGE_SIZE = 100;
    private static final long MAX_PAGE = 1_000_000;

    private final JdbcTemplate jdbc;
    private final ServerProperties serverProperties;
    private final QueryProperties queryProperties;

    public GenericQueryService(DataSource dataSource, ServerProperties serverProperties,
                               QueryProperties queryProperties) {
        // One template for the whole application: the routing datasource picks
        // the IBM i server per request, so no per-request template is needed.
        this.jdbc = new JdbcTemplate(dataSource);
        this.serverProperties = serverProperties;
        this.queryProperties = queryProperties;
    }

    public PageResult query(String serverId, String library, String table,
                            long page, long size, String sort) {
        ServerProperties.ServerDef server = serverProperties.getServers().get(serverId);
        if (server == null) {
            throw new ApiException(ErrorCode.SERVER_NOT_FOUND, "Unknown server: " + serverId);
        }

        String qualified = library.toUpperCase() + "." + table.toUpperCase();
        boolean allowed = server.getAllowedTables().stream().anyMatch(t -> t.equalsIgnoreCase(qualified));
        if (!allowed) {
            throw new ApiException(ErrorCode.TABLE_NOT_ALLOWED, "Table is not allowed: " + qualified);
        }

        if (page < 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "page must be >= 0");
        }
        if (page > MAX_PAGE) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "page must be <= " + MAX_PAGE);
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.INVALID_REQUEST,
                    "size must be between 1 and " + MAX_PAGE_SIZE);
        }
        long offset = page * size;

        long startNanos = System.nanoTime();
        try {
            List<String> columns = columns(qualified);
            String sortColumn = sortColumn(columns, sort);
            String orderBy = " ORDER BY \"" + sortColumn.replace("\"", "\"\"") + "\"";

            Long count = jdbc.queryForObject("SELECT COUNT(*) FROM " + qualified, Long.class);
            long total = count == null ? 0 : count;
            String sql = "SELECT * FROM " + qualified + orderBy
                    + " OFFSET " + offset + " ROWS FETCH NEXT " + size + " ROWS ONLY";
            return jdbc.query(sql, rs -> {
                ResultSetMetaData meta = rs.getMetaData();
                int columnCount = meta.getColumnCount();
                List<String> resultColumns = new ArrayList<>();
                for (int i = 1; i <= columnCount; i++) {
                    resultColumns.add(meta.getColumnLabel(i));
                }
                List<List<Object>> rows = new ArrayList<>();
                while (rs.next()) {
                    List<Object> row = new ArrayList<>();
                    for (int i = 1; i <= columnCount; i++) {
                        row.add(rs.getObject(i));
                    }
                    rows.add(row);
                }
                return new PageResult(resultColumns, rows, page, size, total);
            });
        } catch (DataAccessException e) {
            log.error("Generic query failed for {}", qualified, e);
            throw new ApiException(ErrorCode.IBM_I_ERROR, "Query failed", e);
        } finally {
            logSlowQuery(qualified, startNanos);
        }
    }

    /**
     * Logs a warning when the query exceeded the configured threshold. Only the
     * table name and timings are logged, never filter values or rows.
     */
    private void logSlowQuery(String table, long startNanos) {
        long durationMs = (System.nanoTime() - startNanos) / 1_000_000;
        long thresholdMs = queryProperties.effectiveSlowThresholdMs();
        if (thresholdMs > 0 && durationMs > thresholdMs) {
            log.warn("SLOW QUERY table={} durationMs={} thresholdMs={}",
                    table, durationMs, thresholdMs);
        }
    }

    private List<String> columns(String qualified) {
        return jdbc.query("SELECT * FROM " + qualified + " OFFSET 0 ROWS FETCH NEXT 1 ROWS ONLY",
                rs -> {
                    ResultSetMetaData meta = rs.getMetaData();
                    List<String> columns = new ArrayList<>();
                    for (int i = 1; i <= meta.getColumnCount(); i++) {
                        columns.add(meta.getColumnLabel(i));
                    }
                    return columns;
                });
    }

    private String sortColumn(List<String> columns, String sort) {
        if (columns.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Table has no columns");
        }
        if (!StringUtils.hasText(sort)) {
            return columns.get(0);
        }
        String requested = sort.trim();
        return columns.stream()
                .filter(column -> column.equalsIgnoreCase(requested))
                .findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_REQUEST,
                        "Unknown sort column: " + requested));
    }
}
