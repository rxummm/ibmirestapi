package com.example.ibmirestapi.control;

import com.example.ibmirestapi.config.SecurityProperties;
import com.example.ibmirestapi.config.ServerProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.DependsOn;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Loads the server and client registries from the control database.
 *
 * <p>When the control tables contain rows they are authoritative and the
 * application.yml entries are ignored. When they are empty (or the control
 * database is unavailable) the yml configuration stays in effect, so local
 * development and tests keep working.
 */
@Slf4j
@Service
@DependsOn("controlSchemaService")
@RequiredArgsConstructor
public class ControlRepository {

    private final JdbcTemplate controlJdbcTemplate;

    public void applyTo(ServerProperties serverProperties, SecurityProperties securityProperties) {
        try {
            applyServers(serverProperties);
            applyClients(securityProperties);
        } catch (DataAccessException e) {
            log.info("Control database has no configuration yet; using application.yml");
        }
    }

    /**
     * Re-reads the server registry (used by the pool reload endpoint). When the
     * control table is empty the yml configuration stays in effect.
     */
    public void reloadServers(ServerProperties serverProperties) {
        try {
            applyServers(serverProperties);
        } catch (DataAccessException e) {
            log.info("Server registry is not readable; keeping the current configuration");
        }
    }

    private void applyServers(ServerProperties serverProperties) {
        List<Map<String, Object>> rows = controlJdbcTemplate.queryForList(
                "SELECT SERVER_ID, DESCRIPTION, HOST, DEFAULT_LIBRARY, MOCK, POOL_SIZE, JDBC_URL"
                        + " FROM IBMI_SERVER WHERE ENABLED = 'Y'");
        if (rows.isEmpty()) {
            return;
        }

        Map<String, ServerProperties.ServerDef> previous = serverProperties.getServers();
        Map<String, ServerProperties.ServerDef> servers = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String serverId = text(row, "SERVER_ID");
            ServerProperties.ServerDef def = new ServerProperties.ServerDef();
            def.setDescription(text(row, "DESCRIPTION"));
            def.setHost(text(row, "HOST"));
            def.setDefaultLibrary(text(row, "DEFAULT_LIBRARY"));
            def.setJdbcUrl(text(row, "JDBC_URL"));
            def.setMock("Y".equalsIgnoreCase(text(row, "MOCK")));
            Object poolSize = row.get("POOL_SIZE");
            if (poolSize instanceof Number) {
                def.setPoolSize(((Number) poolSize).intValue());
            }
            // Per-server table mappings, SSL and pool tuning are deployment
            // configuration that the control registry does not store; keep the
            // yml values.
            ServerProperties.ServerDef old = previous.get(serverId);
            if (old != null) {
                if (old.getTables() != null) {
                    def.setTables(new LinkedHashMap<>(old.getTables()));
                }
                def.setSecure(old.isSecure());
                def.setConnectionTimeoutMs(old.getConnectionTimeoutMs());
                def.setIdleTimeoutMs(old.getIdleTimeoutMs());
                def.setMaxLifetimeMs(old.getMaxLifetimeMs());
                def.setLeakDetectionThresholdMs(old.getLeakDetectionThresholdMs());
            }
            servers.put(serverId, def);
        }

        controlJdbcTemplate.queryForList("SELECT SERVER_ID, CAPABILITY FROM IBMI_SERVER_CAPABILITY")
                .forEach(row -> {
                    ServerProperties.ServerDef def = servers.get(text(row, "SERVER_ID"));
                    if (def != null) {
                        def.getCapabilities().add(text(row, "CAPABILITY"));
                    }
                });

        controlJdbcTemplate.queryForList("SELECT SERVER_ID, LIBRARY_NAME, TABLE_NAME FROM IBMI_SERVER_TABLE")
                .forEach(row -> {
                    ServerProperties.ServerDef def = servers.get(text(row, "SERVER_ID"));
                    if (def != null) {
                        def.getAllowedTables().add(
                                text(row, "LIBRARY_NAME") + "." + text(row, "TABLE_NAME"));
                    }
                });

        serverProperties.setServers(servers);
        log.warn("Server registry loaded from control database ({} servers); application.yml entries are ignored",
                servers.size());
    }

    private void applyClients(SecurityProperties securityProperties) {
        List<SecurityProperties.ClientDef> clients = readClients();
        if (clients.isEmpty()) {
            return;
        }

        securityProperties.setClients(clients);
        log.warn("Client registry loaded from control database ({} clients)", clients.size());
    }

    /**
     * Re-reads the enabled clients from the control database and replaces the
     * in-memory registry. Used after administrative writes so changes take
     * effect without a restart (unlike startup, an empty result clears the
     * registry, otherwise the last disabled client would stay usable).
     */
    public void reloadClients(SecurityProperties securityProperties) {
        List<SecurityProperties.ClientDef> clients = readClients();
        securityProperties.setClients(clients);
        log.info("Client registry reloaded from control database ({} enabled clients)", clients.size());
    }

    /**
     * Reads every enabled client with its scopes and server ACL from the
     * control database.
     */
    public List<SecurityProperties.ClientDef> readClients() {
        List<Map<String, Object>> rows = controlJdbcTemplate.queryForList(
                "SELECT CLIENT_ID, SECRET_HASH FROM API_CLIENT WHERE ENABLED = 'Y' ORDER BY CLIENT_ID");

        List<SecurityProperties.ClientDef> clients = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            SecurityProperties.ClientDef client = new SecurityProperties.ClientDef();
            client.setId(text(row, "CLIENT_ID"));
            client.setSecret(text(row, "SECRET_HASH"));
            client.setScopes(controlJdbcTemplate.queryForList(
                    "SELECT SCOPE_NAME FROM API_CLIENT_SCOPE WHERE CLIENT_ID = ?",
                    String.class, client.getId()));
            client.setServers(controlJdbcTemplate.queryForList(
                    "SELECT SERVER_ID FROM API_CLIENT_SERVER WHERE CLIENT_ID = ?",
                    String.class, client.getId()));
            clients.add(client);
        }
        return clients;
    }

    private String text(Map<String, Object> row, String column) {
        Object value = row.get(column);
        return value == null ? null : String.valueOf(value);
    }
}
