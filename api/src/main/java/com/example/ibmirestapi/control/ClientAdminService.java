package com.example.ibmirestapi.control;

import com.example.ibmirestapi.audit.AuditEvent;
import com.example.ibmirestapi.audit.AuditService;
import com.example.ibmirestapi.config.SecurityProperties;
import com.example.ibmirestapi.config.ServerProperties;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.web.dto.ClientCreateRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * Administration of the API_CLIENT / API_CLIENT_SCOPE / API_CLIENT_SERVER
 * tables in the control database.
 *
 * <p>Secrets are generated here, returned exactly once and stored only as a
 * BCrypt hash. Every write reloads the in-memory client registry so the change
 * takes effect immediately.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClientAdminService {

    private static final int SECRET_BYTES = 32;
    private static final int MAX_CLIENT_ID = 80;
    private static final int MAX_SCOPE = 60;
    private static final int MAX_SERVERS = 20;
    private static final int MAX_DETAIL = 500;

    private final JdbcTemplate controlJdbcTemplate;
    private final SecurityProperties securityProperties;
    private final ServerProperties serverProperties;
    private final ControlRepository controlRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final SecureRandom secureRandom = new SecureRandom();

    @Transactional("controlTransactionManager")
    public Map<String, Object> create(ClientCreateRequest request, String admin) {
        if (request == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Request body is required");
        }
        String clientId = required(request.getClientId(), "clientId");
        checkLength(clientId, MAX_CLIENT_ID, "clientId");
        if (exists(clientId)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Client 已存在: " + clientId);
        }
        List<String> scopes = validateScopes(request.getScopes());
        List<String> servers = validateServers(request.getServers());

        String secret = newSecret();
        Timestamp now = Timestamp.from(Instant.now());
        controlJdbcTemplate.update(
                "INSERT INTO API_CLIENT (CLIENT_ID, SECRET_HASH, ENABLED, CREATED_AT, UPDATED_AT)"
                        + " VALUES (?,?,?,?,?)",
                clientId, passwordEncoder.encode(secret), "Y", now, now);
        replaceScopes(clientId, scopes);
        replaceServers(clientId, servers);

        controlRepository.reloadClients(securityProperties);
        recordAudit("CLIENT_CREATE", clientId,
                "admin=" + admin + " scopes=" + scopes + " servers=" + servers);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("clientId", clientId);
        result.put("secret", secret);
        return result;
    }

    @Transactional("controlTransactionManager")
    public Map<String, Object> update(String clientId, Map<String, Object> patch, String admin) {
        String id = required(clientId, "clientId");
        requireExists(id);
        if (patch == null) {
            patch = Map.of();
        }

        if (patch.containsKey("scopes")) {
            replaceScopes(id, validateScopes(asList(patch.get("scopes"))));
        }
        if (patch.containsKey("servers")) {
            replaceServers(id, validateServers(asList(patch.get("servers"))));
        }
        boolean enabledChanged = false;
        String enabled = null;
        if (patch.containsKey("enabled")) {
            enabled = normalizeEnabled(patch.get("enabled"));
            enabledChanged = true;
            controlJdbcTemplate.update("UPDATE API_CLIENT SET ENABLED = ? WHERE CLIENT_ID = ?", enabled, id);
        }
        controlJdbcTemplate.update("UPDATE API_CLIENT SET UPDATED_AT = ? WHERE CLIENT_ID = ?",
                Timestamp.from(Instant.now()), id);

        controlRepository.reloadClients(securityProperties);
        recordAudit("CLIENT_UPDATE", id, "admin=" + admin
                + " scopes=" + (patch.containsKey("scopes") ? "changed" : "-")
                + " servers=" + (patch.containsKey("servers") ? "changed" : "-")
                + " enabled=" + (enabledChanged ? enabled : "-"));

        return describe(id);
    }

    @Transactional("controlTransactionManager")
    public Map<String, Object> rotateSecret(String clientId, String admin) {
        String id = required(clientId, "clientId");
        requireExists(id);

        String secret = newSecret();
        controlJdbcTemplate.update(
                "UPDATE API_CLIENT SET SECRET_HASH = ?, UPDATED_AT = ? WHERE CLIENT_ID = ?",
                passwordEncoder.encode(secret), Timestamp.from(Instant.now()), id);

        controlRepository.reloadClients(securityProperties);
        recordAudit("CLIENT_ROTATE_SECRET", id, "admin=" + admin);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("clientId", id);
        result.put("secret", secret);
        return result;
    }

    @Transactional("controlTransactionManager")
    public Map<String, Object> disable(String clientId, String admin) {
        String id = required(clientId, "clientId");
        int updated = controlJdbcTemplate.update(
                "UPDATE API_CLIENT SET ENABLED = 'N', UPDATED_AT = ? WHERE CLIENT_ID = ?",
                Timestamp.from(Instant.now()), id);
        if (updated == 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Client 不存在: " + id);
        }

        controlRepository.reloadClients(securityProperties);
        recordAudit("CLIENT_DISABLE", id, "admin=" + admin);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("clientId", id);
        result.put("enabled", "N");
        return result;
    }

    private Map<String, Object> describe(String clientId) {
        Map<String, Object> row = controlJdbcTemplate.queryForMap(
                "SELECT CLIENT_ID, ENABLED FROM API_CLIENT WHERE CLIENT_ID = ?", clientId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("clientId", row.get("CLIENT_ID"));
        result.put("enabled", row.get("ENABLED"));
        result.put("scopes", controlJdbcTemplate.queryForList(
                "SELECT SCOPE_NAME FROM API_CLIENT_SCOPE WHERE CLIENT_ID = ? ORDER BY SCOPE_NAME",
                String.class, clientId));
        result.put("servers", controlJdbcTemplate.queryForList(
                "SELECT SERVER_ID FROM API_CLIENT_SERVER WHERE CLIENT_ID = ? ORDER BY SERVER_ID",
                String.class, clientId));
        return result;
    }

    private void replaceScopes(String clientId, List<String> scopes) {
        controlJdbcTemplate.update("DELETE FROM API_CLIENT_SCOPE WHERE CLIENT_ID = ?", clientId);
        for (String scope : scopes) {
            controlJdbcTemplate.update(
                    "INSERT INTO API_CLIENT_SCOPE (CLIENT_ID, SCOPE_NAME) VALUES (?,?)", clientId, scope);
        }
    }

    private void replaceServers(String clientId, List<String> servers) {
        controlJdbcTemplate.update("DELETE FROM API_CLIENT_SERVER WHERE CLIENT_ID = ?", clientId);
        for (String server : servers) {
            controlJdbcTemplate.update(
                    "INSERT INTO API_CLIENT_SERVER (CLIENT_ID, SERVER_ID) VALUES (?,?)", clientId, server);
        }
    }

    private boolean exists(String clientId) {
        Long count = controlJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM API_CLIENT WHERE CLIENT_ID = ?", Long.class, clientId);
        return count != null && count > 0;
    }

    private void requireExists(String clientId) {
        if (!exists(clientId)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Client 不存在: " + clientId);
        }
    }

    private List<String> validateScopes(List<String> scopes) {
        if (scopes == null || scopes.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "scopes 不能为空");
        }
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (String scope : scopes) {
            String value = required(scope, "scope");
            checkLength(value, MAX_SCOPE, "scope");
            result.add(value);
        }
        return new ArrayList<>(result);
    }

    private List<String> validateServers(List<String> servers) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        if (servers != null) {
            for (String server : servers) {
                String value = required(server, "serverId");
                if (!serverProperties.getServers().containsKey(value)) {
                    throw new ApiException(ErrorCode.INVALID_REQUEST, "服务器不存在: " + value);
                }
                result.add(value);
            }
        }
        if (result.size() > MAX_SERVERS) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "servers 不能超过 " + MAX_SERVERS + " 个");
        }
        return new ArrayList<>(result);
    }

    private String normalizeEnabled(Object value) {
        if (value instanceof Boolean) {
            return ((Boolean) value) ? "Y" : "N";
        }
        String text = value == null ? null : String.valueOf(value).trim().toUpperCase();
        if ("Y".equals(text) || "TRUE".equals(text) || "1".equals(text)) {
            return "Y";
        }
        if ("N".equals(text) || "FALSE".equals(text) || "0".equals(text)) {
            return "N";
        }
        throw new ApiException(ErrorCode.INVALID_REQUEST, "enabled 只能是 true/false 或 Y/N");
    }

    @SuppressWarnings("unchecked")
    private List<String> asList(Object value) {
        if (value == null) {
            return null;
        }
        if (!(value instanceof List)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "必须是数组");
        }
        return ((List<Object>) value).stream()
                .map(item -> item == null ? null : String.valueOf(item))
                .collect(java.util.stream.Collectors.toList());
    }

    private String newSecret() {
        byte[] bytes = new byte[SECRET_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private void recordAudit(String eventType, String clientId, String detail) {
        AuditEvent event = new AuditEvent();
        event.setEventType(eventType);
        event.setClientId(clientId);
        event.setDetail(truncate(detail, MAX_DETAIL));
        auditService.record(event);
        log.info("audit {} client={} {}", eventType.toLowerCase(), clientId, truncate(detail, MAX_DETAIL));
    }

    private String required(String value, String field) {
        if (!StringUtils.hasText(value)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, field + " 不能为空");
        }
        return value.trim();
    }

    private void checkLength(String value, int max, String field) {
        if (value != null && value.length() > max) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, field + " 长度不能超过 " + max);
        }
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
