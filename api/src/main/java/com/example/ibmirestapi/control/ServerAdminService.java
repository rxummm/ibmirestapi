package com.example.ibmirestapi.control;

import com.example.ibmirestapi.audit.AuditEvent;
import com.example.ibmirestapi.audit.AuditService;
import com.example.ibmirestapi.config.ServerPoolManager;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.web.dto.ServerUpsertRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Administration of the IBMI_SERVER / IBMI_SERVER_CAPABILITY /
 * IBMI_SERVER_TABLE registry in the control database.
 *
 * <p>Connection pools are built once at startup from the registry, so writes
 * here only take effect after a restart. Every response therefore carries
 * {@code restartRequired: true}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ServerAdminService {

    private static final Pattern QUALIFIED_TABLE =
            Pattern.compile("^([A-Za-z0-9_$#@]+)\\.([A-Za-z0-9_$#@]+)$");
    private static final int MAX_SERVER_ID = 20;
    private static final int MAX_DESCRIPTION = 120;
    private static final int MAX_HOST = 120;
    private static final int MAX_LIBRARY = 20;
    private static final int MAX_JDBC_URL = 300;
    private static final int MAX_CAPABILITY = 40;
    private static final int MAX_CAPABILITIES = 20;
    private static final int MAX_TABLES = 50;
    private static final int MAX_DETAIL = 500;
    private static final int MAX_POOL_SIZE = 50;

    private final JdbcTemplate controlJdbcTemplate;
    private final AuditService auditService;
    private final ServerPoolManager serverPoolManager;

    @Transactional("controlTransactionManager")
    public Map<String, Object> create(ServerUpsertRequest request, String admin) {
        if (request == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Request body is required");
        }
        String serverId = normalizeId(request.getServerId());
        if (exists(serverId)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "服务器已存在: " + serverId);
        }

        request.setServerId(serverId);
        normalize(request);
        validate(request);

        Timestamp now = Timestamp.from(Instant.now());
        controlJdbcTemplate.update(
                "INSERT INTO IBMI_SERVER (SERVER_ID, DESCRIPTION, HOST, DEFAULT_LIBRARY, MOCK,"
                        + " POOL_SIZE, JDBC_URL, ENABLED, CREATED_AT, UPDATED_AT)"
                        + " VALUES (?,?,?,?,?,?,?,?,?,?)",
                serverId, request.getDescription(), request.getHost(), request.getDefaultLibrary(),
                request.isMock() ? "Y" : "N", request.getPoolSize(), request.getJdbcUrl(), "Y", now, now);
        replaceCapabilities(serverId, request.getCapabilities());
        replaceTables(serverId, request.getAllowedTables());

        recordAudit("SERVER_CREATE", serverId, admin + " mock=" + request.isMock()
                + " host=" + request.getHost() + " tables=" + request.getAllowedTables().size());

        return result(serverId, true);
    }

    @Transactional("controlTransactionManager")
    public Map<String, Object> update(String serverId, Map<String, Object> patch, String admin) {
        String id = normalizeId(serverId);
        ServerUpsertRequest current = load(id);
        if (patch != null) {
            applyPatch(current, patch);
        }
        normalize(current);
        validate(current);

        controlJdbcTemplate.update(
                "UPDATE IBMI_SERVER SET DESCRIPTION=?, HOST=?, DEFAULT_LIBRARY=?, MOCK=?,"
                        + " POOL_SIZE=?, JDBC_URL=?, UPDATED_AT=? WHERE SERVER_ID=?",
                current.getDescription(), current.getHost(), current.getDefaultLibrary(),
                current.isMock() ? "Y" : "N", current.getPoolSize(), current.getJdbcUrl(),
                Timestamp.from(Instant.now()), id);

        boolean capabilitiesChanged = patch != null && patch.containsKey("capabilities");
        boolean tablesChanged = patch != null && patch.containsKey("allowedTables");
        if (capabilitiesChanged) {
            replaceCapabilities(id, current.getCapabilities());
        }
        if (tablesChanged) {
            replaceTables(id, current.getAllowedTables());
        }

        recordAudit("SERVER_UPDATE", id, admin
                + " capabilities=" + (capabilitiesChanged ? "changed" : "-")
                + " tables=" + (tablesChanged ? "changed" : "-")
                + " mock=" + current.isMock());

        Map<String, Object> result = describe(id);
        result.put("restartRequired", true);
        return result;
    }

    @Transactional("controlTransactionManager")
    public Map<String, Object> delete(String serverId, String admin) {
        String id = normalizeId(serverId);
        if (!exists(id)) {
            throw new ApiException(ErrorCode.SERVER_NOT_FOUND, "服务器不存在: " + id);
        }

        controlJdbcTemplate.update("DELETE FROM IBMI_SERVER_CAPABILITY WHERE SERVER_ID = ?", id);
        controlJdbcTemplate.update("DELETE FROM IBMI_SERVER_TABLE WHERE SERVER_ID = ?", id);
        controlJdbcTemplate.update("DELETE FROM IBMI_SERVER WHERE SERVER_ID = ?", id);
        serverPoolManager.close(id);

        recordAudit("SERVER_DELETE", id, admin);
        return result(id, true);
    }

    private void applyPatch(ServerUpsertRequest current, Map<String, Object> patch) {
        if (patch.containsKey("description")) {
            current.setDescription(asText(patch.get("description")));
        }
        if (patch.containsKey("host")) {
            current.setHost(asText(patch.get("host")));
        }
        if (patch.containsKey("defaultLibrary")) {
            current.setDefaultLibrary(asText(patch.get("defaultLibrary")));
        }
        if (patch.containsKey("jdbcUrl")) {
            current.setJdbcUrl(asText(patch.get("jdbcUrl")));
        }
        if (patch.containsKey("mock")) {
            current.setMock(asBoolean(patch.get("mock")));
        }
        if (patch.containsKey("poolSize")) {
            current.setPoolSize(asInteger(patch.get("poolSize")));
        }
        if (patch.containsKey("capabilities")) {
            current.setCapabilities(asList(patch.get("capabilities")));
        }
        if (patch.containsKey("allowedTables")) {
            current.setAllowedTables(asList(patch.get("allowedTables")));
        }
    }

    private ServerUpsertRequest load(String serverId) {
        Map<String, Object> row;
        try {
            row = controlJdbcTemplate.queryForMap(
                    "SELECT SERVER_ID, DESCRIPTION, HOST, DEFAULT_LIBRARY, MOCK, POOL_SIZE, JDBC_URL"
                            + " FROM IBMI_SERVER WHERE SERVER_ID = ?", serverId);
        } catch (EmptyResultDataAccessException e) {
            throw new ApiException(ErrorCode.SERVER_NOT_FOUND, "服务器不存在: " + serverId);
        }

        ServerUpsertRequest request = new ServerUpsertRequest();
        request.setServerId(serverId);
        request.setDescription(text(row, "DESCRIPTION"));
        request.setHost(text(row, "HOST"));
        request.setDefaultLibrary(text(row, "DEFAULT_LIBRARY"));
        request.setJdbcUrl(text(row, "JDBC_URL"));
        request.setMock("Y".equalsIgnoreCase(text(row, "MOCK")));
        Object poolSize = row.get("POOL_SIZE");
        request.setPoolSize(poolSize instanceof Number ? ((Number) poolSize).intValue() : 3);
        request.setCapabilities(controlJdbcTemplate.queryForList(
                "SELECT CAPABILITY FROM IBMI_SERVER_CAPABILITY WHERE SERVER_ID = ? ORDER BY CAPABILITY",
                String.class, serverId));
        request.setAllowedTables(controlJdbcTemplate.query(
                "SELECT LIBRARY_NAME, TABLE_NAME FROM IBMI_SERVER_TABLE WHERE SERVER_ID = ?",
                (rs, rowNum) -> rs.getString("LIBRARY_NAME") + "." + rs.getString("TABLE_NAME"), serverId));
        return request;
    }

    private Map<String, Object> describe(String serverId) {
        Map<String, Object> row = controlJdbcTemplate.queryForMap(
                "SELECT SERVER_ID, DESCRIPTION, HOST, DEFAULT_LIBRARY, MOCK, POOL_SIZE"
                        + " FROM IBMI_SERVER WHERE SERVER_ID = ?", serverId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("serverId", row.get("SERVER_ID"));
        result.put("description", row.get("DESCRIPTION"));
        result.put("host", row.get("HOST"));
        result.put("defaultLibrary", row.get("DEFAULT_LIBRARY"));
        result.put("mock", "Y".equalsIgnoreCase(text(row, "MOCK")));
        Object poolSize = row.get("POOL_SIZE");
        result.put("poolSize", poolSize instanceof Number ? ((Number) poolSize).intValue() : 3);
        result.put("capabilities", controlJdbcTemplate.queryForList(
                "SELECT CAPABILITY FROM IBMI_SERVER_CAPABILITY WHERE SERVER_ID = ? ORDER BY CAPABILITY",
                String.class, serverId));
        result.put("allowedTables", controlJdbcTemplate.query(
                "SELECT LIBRARY_NAME, TABLE_NAME FROM IBMI_SERVER_TABLE WHERE SERVER_ID = ?",
                (rs, rowNum) -> rs.getString("LIBRARY_NAME") + "." + rs.getString("TABLE_NAME"), serverId));
        return result;
    }

    private Map<String, Object> result(String serverId, boolean restartRequired) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("serverId", serverId);
        result.put("restartRequired", restartRequired);
        return result;
    }

    private void replaceCapabilities(String serverId, List<String> capabilities) {
        controlJdbcTemplate.update("DELETE FROM IBMI_SERVER_CAPABILITY WHERE SERVER_ID = ?", serverId);
        for (String capability : capabilities) {
            controlJdbcTemplate.update(
                    "INSERT INTO IBMI_SERVER_CAPABILITY (SERVER_ID, CAPABILITY) VALUES (?,?)",
                    serverId, capability);
        }
    }

    private void replaceTables(String serverId, List<String> tables) {
        controlJdbcTemplate.update("DELETE FROM IBMI_SERVER_TABLE WHERE SERVER_ID = ?", serverId);
        for (String table : tables) {
            Matcher matcher = QUALIFIED_TABLE.matcher(table);
            if (!matcher.matches()) {
                continue;
            }
            controlJdbcTemplate.update(
                    "INSERT INTO IBMI_SERVER_TABLE (SERVER_ID, LIBRARY_NAME, TABLE_NAME) VALUES (?,?,?)",
                    serverId, matcher.group(1).toUpperCase(Locale.ROOT),
                    matcher.group(2).toUpperCase(Locale.ROOT));
        }
    }

    private boolean exists(String serverId) {
        Long count = controlJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM IBMI_SERVER WHERE SERVER_ID = ?", Long.class, serverId);
        return count != null && count > 0;
    }

    private String normalizeId(String serverId) {
        if (!StringUtils.hasText(serverId)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "serverId 不能为空");
        }
        String id = serverId.trim().toUpperCase(Locale.ROOT);
        if (id.length() > MAX_SERVER_ID) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "serverId 长度不能超过 " + MAX_SERVER_ID);
        }
        return id;
    }

    private void normalize(ServerUpsertRequest request) {
        request.setDescription(trimToNull(request.getDescription()));
        request.setHost(trimToNull(request.getHost()));
        request.setJdbcUrl(trimToNull(request.getJdbcUrl()));
        request.setDefaultLibrary(trimToNull(request.getDefaultLibrary()));
        if (request.getDefaultLibrary() != null) {
            request.setDefaultLibrary(request.getDefaultLibrary().toUpperCase(Locale.ROOT));
        }
        if (request.getPoolSize() == null) {
            request.setPoolSize(3);
        }
        request.setCapabilities(normalizeCapabilities(request.getCapabilities()));
        request.setAllowedTables(normalizeTables(request.getAllowedTables()));
    }

    private List<String> normalizeCapabilities(List<String> capabilities) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        if (capabilities != null) {
            for (String capability : capabilities) {
                if (StringUtils.hasText(capability)) {
                    result.add(capability.trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        return new ArrayList<>(result);
    }

    private List<String> normalizeTables(List<String> tables) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        if (tables != null) {
            for (String table : tables) {
                if (StringUtils.hasText(table)) {
                    result.add(table.trim().toUpperCase(Locale.ROOT));
                }
            }
        }
        return new ArrayList<>(result);
    }

    private void validate(ServerUpsertRequest request) {
        if (request.getDescription() != null && request.getDescription().length() > MAX_DESCRIPTION) {
            throw invalid("description 长度不能超过 " + MAX_DESCRIPTION);
        }
        if (request.getHost() != null && request.getHost().length() > MAX_HOST) {
            throw invalid("host 长度不能超过 " + MAX_HOST);
        }
        if (request.getJdbcUrl() != null && request.getJdbcUrl().length() > MAX_JDBC_URL) {
            throw invalid("jdbcUrl 长度不能超过 " + MAX_JDBC_URL);
        }
        if (request.getDefaultLibrary() != null && request.getDefaultLibrary().length() > MAX_LIBRARY) {
            throw invalid("defaultLibrary 长度不能超过 " + MAX_LIBRARY);
        }
        if (request.getPoolSize() < 1 || request.getPoolSize() > MAX_POOL_SIZE) {
            throw invalid("poolSize 必须在 1 到 " + MAX_POOL_SIZE + " 之间");
        }

        if (!StringUtils.hasText(request.getHost()) && !StringUtils.hasText(request.getJdbcUrl())) {
            throw invalid("host 与 jdbcUrl 至少配置一个");
        }
        if (request.isMock() && !StringUtils.hasText(request.getJdbcUrl())) {
            throw invalid("mock 服务器必须配置 jdbcUrl（例如 H2 内存库）");
        }

        if (request.getCapabilities().size() > MAX_CAPABILITIES) {
            throw invalid("capabilities 不能超过 " + MAX_CAPABILITIES + " 个");
        }
        for (String capability : request.getCapabilities()) {
            if (capability.length() > MAX_CAPABILITY) {
                throw invalid("capability 长度不能超过 " + MAX_CAPABILITY + ": " + capability);
            }
        }

        if (request.getAllowedTables().size() > MAX_TABLES) {
            throw invalid("allowedTables 不能超过 " + MAX_TABLES + " 个");
        }
        for (String table : request.getAllowedTables()) {
            Matcher matcher = QUALIFIED_TABLE.matcher(table);
            if (!matcher.matches()
                    || matcher.group(1).length() > MAX_LIBRARY
                    || matcher.group(2).length() > 40) {
                throw invalid("allowedTables 必须是 LIB.TABLE 格式（库名≤20，表名≤40）: " + table);
            }
        }
    }

    private ApiException invalid(String message) {
        return new ApiException(ErrorCode.INVALID_REQUEST, message);
    }

    private void recordAudit(String eventType, String serverId, String detail) {
        String safeDetail = truncate(detail, MAX_DETAIL);
        AuditEvent event = new AuditEvent();
        event.setEventType(eventType);
        event.setServerId(serverId);
        event.setDetail(safeDetail);
        auditService.record(event);
        log.info("audit {} server={} {}", eventType.toLowerCase(Locale.ROOT), serverId, safeDetail);
    }

    private String asText(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private boolean asBoolean(Object value) {
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        String text = value == null ? "" : String.valueOf(value).trim().toUpperCase(Locale.ROOT);
        if ("Y".equals(text) || "TRUE".equals(text) || "1".equals(text)) {
            return true;
        }
        if ("N".equals(text) || "FALSE".equals(text) || "0".equals(text) || text.isEmpty()) {
            return false;
        }
        throw invalid("mock 只能是 true/false 或 Y/N");
    }

    private Integer asInteger(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return Integer.valueOf(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            throw invalid("poolSize 必须是数字");
        }
    }

    @SuppressWarnings("unchecked")
    private List<String> asList(Object value) {
        if (value == null) {
            return new ArrayList<>();
        }
        if (!(value instanceof List)) {
            throw invalid("必须是数组");
        }
        List<String> result = new ArrayList<>();
        for (Object item : (List<Object>) value) {
            if (item != null) {
                result.add(String.valueOf(item));
            }
        }
        return result;
    }

    private String text(Map<String, Object> row, String column) {
        Object value = row.get(column);
        return value == null ? null : String.valueOf(value);
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
