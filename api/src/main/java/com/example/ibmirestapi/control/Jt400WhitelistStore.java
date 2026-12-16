package com.example.ibmirestapi.control;

import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Control-database storage for the jt400 command/program allow-lists.
 *
 * <p>The enabled patterns are cached for 30 seconds because they are read on
 * every command/program check. Writes through this store and
 * {@link #invalidateCommands()} / {@link #invalidatePrograms()} drop the cache
 * immediately, so admin changes apply without waiting for the TTL.
 *
 * <p>When the control tables are empty or unavailable the caller falls back to
 * {@code app.commands.allowed} / {@code app.programs.allowed}; this store only
 * reports what is in the control database.
 */
@Slf4j
@Component
public class Jt400WhitelistStore {

    private static final long CACHE_TTL_MS = 30_000;
    private static final String ENABLED_COMMANDS =
            "SELECT COMMAND_PATTERN FROM COMMAND_WHITELIST WHERE ENABLED = 'Y' ORDER BY COMMAND_PATTERN";
    private static final String ENABLED_PROGRAMS =
            "SELECT PROGRAM_PATH FROM PROGRAM_WHITELIST WHERE ENABLED = 'Y' ORDER BY PROGRAM_PATH";
    private static final String COMMAND_COLUMNS =
            "ID, COMMAND_PATTERN, ENABLED, REMARK, CREATED_BY, CREATED_AT";
    private static final String PROGRAM_COLUMNS =
            "ID, PROGRAM_PATH, ENABLED, REMARK, CREATED_BY, CREATED_AT";

    private final JdbcTemplate controlJdbcTemplate;

    private volatile Snapshot commandCache;
    private volatile Snapshot programCache;

    public Jt400WhitelistStore(@Qualifier("controlJdbcTemplate") JdbcTemplate controlJdbcTemplate) {
        this.controlJdbcTemplate = controlJdbcTemplate;
    }

    public List<String> enabledCommands() {
        Snapshot cached = commandCache;
        if (cached != null && cached.isFresh()) {
            return cached.values;
        }
        Snapshot fresh = new Snapshot(query(ENABLED_COMMANDS), System.currentTimeMillis());
        commandCache = fresh;
        return fresh.values;
    }

    public List<String> enabledPrograms() {
        Snapshot cached = programCache;
        if (cached != null && cached.isFresh()) {
            return cached.values;
        }
        Snapshot fresh = new Snapshot(query(ENABLED_PROGRAMS), System.currentTimeMillis());
        programCache = fresh;
        return fresh.values;
    }

    public void invalidateCommands() {
        commandCache = null;
    }

    public void invalidatePrograms() {
        programCache = null;
    }

    public List<Map<String, Object>> commands() {
        return controlJdbcTemplate.query(
                "SELECT " + COMMAND_COLUMNS + " FROM COMMAND_WHITELIST ORDER BY COMMAND_PATTERN",
                (rs, rowNum) -> commandRow(rs));
    }

    public List<Map<String, Object>> programs() {
        return controlJdbcTemplate.query(
                "SELECT " + PROGRAM_COLUMNS + " FROM PROGRAM_WHITELIST ORDER BY PROGRAM_PATH",
                (rs, rowNum) -> programRow(rs));
    }

    public boolean commandExists(String pattern) {
        Integer count = controlJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM COMMAND_WHITELIST WHERE UPPER(COMMAND_PATTERN) = UPPER(?)",
                Integer.class, pattern);
        return count != null && count > 0;
    }

    public boolean programExists(String path) {
        Integer count = controlJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM PROGRAM_WHITELIST WHERE UPPER(PROGRAM_PATH) = UPPER(?)",
                Integer.class, path);
        return count != null && count > 0;
    }

    public Map<String, Object> findCommand(String id) {
        List<Map<String, Object>> rows = controlJdbcTemplate.query(
                "SELECT " + COMMAND_COLUMNS + " FROM COMMAND_WHITELIST WHERE ID = ?",
                (rs, rowNum) -> commandRow(rs), id);
        if (rows.isEmpty()) {
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "命令白名单条目不存在: " + id);
        }
        return rows.get(0);
    }

    public Map<String, Object> findProgram(String id) {
        List<Map<String, Object>> rows = controlJdbcTemplate.query(
                "SELECT " + PROGRAM_COLUMNS + " FROM PROGRAM_WHITELIST WHERE ID = ?",
                (rs, rowNum) -> programRow(rs), id);
        if (rows.isEmpty()) {
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "程序白名单条目不存在: " + id);
        }
        return rows.get(0);
    }

    public Map<String, Object> addCommand(String pattern, String remark, String admin) {
        String id = UUID.randomUUID().toString();
        controlJdbcTemplate.update(
                "INSERT INTO COMMAND_WHITELIST"
                        + " (ID, COMMAND_PATTERN, ENABLED, REMARK, CREATED_BY, CREATED_AT)"
                        + " VALUES (?,?,?,?,?,?)",
                id, pattern, "Y", remark, admin, Timestamp.from(Instant.now()));
        invalidateCommands();
        return findCommand(id);
    }

    public Map<String, Object> addProgram(String path, String remark, String admin) {
        String id = UUID.randomUUID().toString();
        controlJdbcTemplate.update(
                "INSERT INTO PROGRAM_WHITELIST"
                        + " (ID, PROGRAM_PATH, ENABLED, REMARK, CREATED_BY, CREATED_AT)"
                        + " VALUES (?,?,?,?,?,?)",
                id, path, "Y", remark, admin, Timestamp.from(Instant.now()));
        invalidatePrograms();
        return findProgram(id);
    }

    public void deleteCommand(String id) {
        controlJdbcTemplate.update("DELETE FROM COMMAND_WHITELIST WHERE ID = ?", id);
        invalidateCommands();
    }

    public void deleteProgram(String id) {
        controlJdbcTemplate.update("DELETE FROM PROGRAM_WHITELIST WHERE ID = ?", id);
        invalidatePrograms();
    }

    private List<String> query(String sql) {
        try {
            return List.copyOf(controlJdbcTemplate.queryForList(sql, String.class));
        } catch (DataAccessException e) {
            log.warn("jt400 whitelist is not readable; falling back to configuration: {}",
                    e.getMostSpecificCause().getMessage());
            return List.of();
        }
    }

    private Map<String, Object> commandRow(ResultSet rs) throws SQLException {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", rs.getString("ID"));
        row.put("pattern", rs.getString("COMMAND_PATTERN"));
        row.put("enabled", rs.getString("ENABLED"));
        row.put("remark", rs.getString("REMARK"));
        row.put("createdBy", rs.getString("CREATED_BY"));
        row.put("createdAt", rs.getTimestamp("CREATED_AT"));
        return row;
    }

    private Map<String, Object> programRow(ResultSet rs) throws SQLException {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", rs.getString("ID"));
        row.put("programPath", rs.getString("PROGRAM_PATH"));
        row.put("enabled", rs.getString("ENABLED"));
        row.put("remark", rs.getString("REMARK"));
        row.put("createdBy", rs.getString("CREATED_BY"));
        row.put("createdAt", rs.getTimestamp("CREATED_AT"));
        return row;
    }

    private static final class Snapshot {
        private final List<String> values;
        private final long loadedAt;

        private Snapshot(List<String> values, long loadedAt) {
            this.values = values;
            this.loadedAt = loadedAt;
        }

        private boolean isFresh() {
            return System.currentTimeMillis() - loadedAt < CACHE_TTL_MS;
        }
    }
}
