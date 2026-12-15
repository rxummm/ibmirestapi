package com.example.ibmirestapi.config;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.Map;

/**
 * Resolves a logical entity table name (for example {@code ORDERS}) to the
 * physical table of the server selected for the current request.
 *
 * <p>A per-server entry ({@code app.servers.<id>.tables.orders}) wins over the
 * global default ({@code app.tables.orders}); without a server context, or
 * without a matching server entry, the global mapping is used.
 */
@Component
@RequiredArgsConstructor
public class TableNameResolver {

    private final TableProperties tableProperties;
    private final ServerProperties serverProperties;

    public String resolve(String tableName) {
        if (!StringUtils.hasText(tableName)) {
            return tableName;
        }
        String logical = tableName.toUpperCase(Locale.ROOT);

        String serverId = ServerContext.get();
        if (serverId != null) {
            ServerProperties.ServerDef server = serverProperties.getServers().get(serverId);
            String mapped = server == null ? null : lookup(server.getTables(), logical);
            if (StringUtils.hasText(mapped)) {
                return mapped;
            }
        }
        return tableProperties.logicalToPhysical().getOrDefault(logical, tableName);
    }

    private String lookup(Map<String, String> tables, String logical) {
        if (tables == null) {
            return null;
        }
        for (Map.Entry<String, String> entry : tables.entrySet()) {
            if (entry.getKey() != null && logical.equalsIgnoreCase(entry.getKey())) {
                return entry.getValue();
            }
        }
        return null;
    }
}
