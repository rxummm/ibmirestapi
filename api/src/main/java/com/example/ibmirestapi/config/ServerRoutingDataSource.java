package com.example.ibmirestapi.config;

import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;

import javax.sql.DataSource;
import java.util.Set;

/**
 * Routes each connection request to the pool of the IBM i server selected
 * for the current request (see {@link ServerContext}).
 *
 * <p>If a server is selected but has no pool (for example because its host is
 * not configured yet), this fails loudly instead of silently falling back to
 * another server's database.
 */
public class ServerRoutingDataSource extends AbstractRoutingDataSource {

    private final Set<String> configuredServers;

    public ServerRoutingDataSource(Set<String> configuredServers) {
        this.configuredServers = configuredServers;
    }

    @Override
    protected Object determineCurrentLookupKey() {
        return ServerContext.get();
    }

    @Override
    protected DataSource determineTargetDataSource() {
        String serverId = ServerContext.get();
        if (serverId != null && !configuredServers.contains(serverId)) {
            throw new ApiException(ErrorCode.SERVER_NOT_FOUND, "Server is not configured: " + serverId);
        }
        return super.determineTargetDataSource();
    }
}
