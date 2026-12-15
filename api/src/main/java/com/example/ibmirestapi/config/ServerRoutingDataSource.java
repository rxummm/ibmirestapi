package com.example.ibmirestapi.config;

import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import org.springframework.jdbc.datasource.AbstractDataSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Routes each connection request to the pool of the IBM i server selected for
 * the current request (see {@link ServerContext}).
 *
 * <p>The target map can be replaced at runtime (see {@link ServerPoolManager});
 * requests always read a consistent snapshot. If a server is selected but has
 * no pool (for example because its host is not configured yet), this fails
 * loudly instead of silently falling back to another server's database.
 */
public class ServerRoutingDataSource extends AbstractDataSource {

    private volatile Map<String, DataSource> targets = Collections.emptyMap();
    private volatile DataSource defaultTarget;

    /**
     * Atomically replaces every routed target. The first entry is the default
     * used when the request does not select a server.
     */
    public synchronized void replaceTargets(Map<String, DataSource> newTargets) {
        Map<String, DataSource> copy = Collections.unmodifiableMap(new LinkedHashMap<>(newTargets));
        this.defaultTarget = copy.isEmpty() ? null : copy.values().iterator().next();
        this.targets = copy;
    }

    public Map<String, DataSource> targets() {
        return targets;
    }

    @Override
    public Connection getConnection() throws SQLException {
        return determineTargetDataSource().getConnection();
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return determineTargetDataSource().getConnection(username, password);
    }

    private DataSource determineTargetDataSource() {
        String serverId = ServerContext.get();
        Map<String, DataSource> current = targets;
        if (serverId != null) {
            DataSource target = current.get(serverId.toUpperCase(Locale.ROOT));
            if (target == null) {
                target = current.get(serverId);
            }
            if (target == null) {
                throw new ApiException(ErrorCode.SERVER_NOT_FOUND, "Server is not configured: " + serverId);
            }
            return target;
        }
        DataSource fallback = defaultTarget;
        if (fallback == null) {
            throw new IllegalStateException("No IBM i server datasource is configured");
        }
        return fallback;
    }
}
