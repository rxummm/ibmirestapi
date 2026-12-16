package com.example.ibmirestapi.config;

import com.example.ibmirestapi.control.ControlRepository;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Owns the Hikari pools of the IBM i servers and publishes them to
 * {@link ServerRoutingDataSource}.
 *
 * <p>Pools used to be created once in the datasource bean, so any registry or
 * connection change required a restart. Creating, rebuilding and closing a
 * pool now happens here, and the routing target map is replaced atomically, so
 * a failed reload keeps the previous pool in place.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ServerPoolManager {

    private final ServerProperties serverProperties;
    private final ServerRoutingDataSource routingDataSource;
    private final ControlRepository controlRepository;

    /** Guarded by {@code this}; insertion order is kept for the default target. */
    private final Map<String, HikariDataSource> pools = new LinkedHashMap<>();

    /** Closes replaced pools once their in-flight connections are returned. */
    private final ExecutorService poolCloser = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "pool-closer");
        thread.setDaemon(true);
        return thread;
    });

    @PostConstruct
    public synchronized void initialize() {
        for (Map.Entry<String, ServerProperties.ServerDef> entry : serverProperties.getServers().entrySet()) {
            String serverId = entry.getKey();
            ServerProperties.ServerDef def = entry.getValue();
            if (!def.isMock() && !StringUtils.hasText(def.getHost())) {
                log.warn("IBM i server {} has no host configured; skipping connection pool", serverId);
                continue;
            }
            pools.put(serverId, createPool(serverId, def));
        }
        if (pools.isEmpty()) {
            throw new IllegalStateException("No IBM i servers configured under app.servers");
        }
        publish();
        pools.forEach((serverId, pool) -> log.info("Registered IBM i server {} (mock={}, url={})",
                serverId, serverProperties.getServers().get(serverId).isMock(), pool.getJdbcUrl()));
    }

    /**
     * Recreates the pool of one server and swaps it in. The old pool is
     * closed only after the new target is visible and its connections have
     * drained, so a failed creation changes nothing and in-flight requests can
     * finish.
     */
    public synchronized void reload(String serverId) {
        String id = normalize(serverId);
        // Pick up registry edits made through the admin API before rebuilding.
        controlRepository.reloadServers(serverProperties);
        ServerProperties.ServerDef def = serverProperties.getServers().get(id);
        if (def == null) {
            throw new ApiException(ErrorCode.SERVER_NOT_FOUND, "Server is not configured: " + id);
        }
        if (!def.isMock() && !StringUtils.hasText(def.getHost())) {
            throw new ApiException(ErrorCode.INVALID_REQUEST,
                    "Server " + id + " has neither host nor jdbcUrl configured");
        }

        HikariDataSource fresh = createPool(id, def);
        HikariDataSource old = pools.put(id, fresh);
        publish();
        if (old != null) {
            closeWhenDrained(old);
        }
        log.info("Reloaded connection pool for IBM i server {} (mock={})", id, def.isMock());
    }

    /**
     * Removes the pool of a deleted server after its connections drain.
     */
    public synchronized void close(String serverId) {
        String id = normalize(serverId);
        HikariDataSource pool = pools.remove(id);
        publish();
        if (pool != null) {
            closeWhenDrained(pool);
            log.info("Closing connection pool for IBM i server {}", id);
        }
    }

    public synchronized boolean hasPool(String serverId) {
        return pools.containsKey(normalize(serverId));
    }

    @PreDestroy
    public synchronized void closeAll() {
        pools.values().forEach(HikariDataSource::close);
        pools.clear();
        poolCloser.shutdownNow();
    }

    /**
     * Waits (up to 60s) until no connection is checked out, then closes the
     * pool. Without the wait, Hikari would abandon connections still used by
     * in-flight requests.
     */
    private void closeWhenDrained(HikariDataSource pool) {
        int drainSeconds = Math.max(serverProperties.getPoolDrainSeconds(), 0);
        poolCloser.execute(() -> {
            try {
                for (int i = 0; i < drainSeconds; i++) {
                    HikariPoolMXBean mxBean = pool.getHikariPoolMXBean();
                    if (mxBean == null || mxBean.getActiveConnections() == 0) {
                        break;
                    }
                    Thread.sleep(1000L);
                }
                HikariPoolMXBean mxBean = pool.getHikariPoolMXBean();
                if (mxBean != null && mxBean.getActiveConnections() > 0) {
                    log.warn("Closing pool {} with {} active connection(s) after {}s drain timeout;"
                                    + " raise app.pool-drain-seconds if long transactions are expected",
                            pool.getPoolName(), mxBean.getActiveConnections(), drainSeconds);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                pool.close();
            }
        });
    }

    private void publish() {
        Map<String, DataSource> snapshot = new LinkedHashMap<>(pools);
        routingDataSource.replaceTargets(snapshot);
    }

    private HikariDataSource createPool(String serverId, ServerProperties.ServerDef def) {
        HikariConfig config = new HikariConfig();
        config.setPoolName("ibmi-" + serverId);
        config.setJdbcUrl(def.resolveJdbcUrl());
        config.setUsername(def.getUsername());
        config.setPassword(def.getPassword());
        config.setMaximumPoolSize(def.getPoolSize());
        // Pool tuning is applied to mock and real servers alike.
        config.setConnectionTimeout(def.getConnectionTimeoutMs());
        config.setIdleTimeout(def.getIdleTimeoutMs());
        config.setMaxLifetime(def.getMaxLifetimeMs());
        if (def.getLeakDetectionThresholdMs() > 0) {
            config.setLeakDetectionThreshold(def.getLeakDetectionThresholdMs());
        }

        if (!def.isMock()) {
            // Do not fail application startup when the IBM i host is unreachable
            // or not configured yet.
            config.setDriverClassName("com.ibm.as400.access.AS400JDBCDriver");
            config.setMinimumIdle(0);
            config.setInitializationFailTimeout(-1);
        }

        HikariDataSource pool = new HikariDataSource(config);
        if (def.isMock()) {
            try {
                initMockData(serverId, pool);
            } catch (RuntimeException e) {
                pool.close();
                throw e;
            }
        }
        return pool;
    }

    private void initMockData(String serverId, DataSource dataSource) {
        String location = "mock/" + serverId.toUpperCase(Locale.ROOT) + ".sql";
        ClassPathResource resource = new ClassPathResource(location);
        if (!resource.exists()) {
            log.warn("No mock script found at {}", location);
            return;
        }
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, resource);
            log.info("Loaded mock data for {} from {}", serverId, location);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to initialize mock data for " + serverId, e);
        }
    }

    private String normalize(String serverId) {
        return serverId == null ? "" : serverId.trim().toUpperCase(Locale.ROOT);
    }
}
