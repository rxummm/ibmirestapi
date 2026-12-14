package com.example.ibmirestapi.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.example.ibmirestapi.control.ControlRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import javax.annotation.PreDestroy;
import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Configuration
@RequiredArgsConstructor
public class ServerDataSourceConfig {

    private final ServerProperties serverProperties;
    private final SecurityProperties securityProperties;
    private final ControlRepository controlRepository;
    private final List<HikariDataSource> pools = new ArrayList<>();

    @Bean
    @Primary
    public DataSource dataSource() {
        controlRepository.applyTo(serverProperties, securityProperties);

        Map<Object, Object> targets = new LinkedHashMap<>();
        Set<String> configured = new LinkedHashSet<>();
        for (Map.Entry<String, ServerProperties.ServerDef> entry : serverProperties.getServers().entrySet()) {
            String serverId = entry.getKey();
            ServerProperties.ServerDef def = entry.getValue();

            if (!def.isMock() && (def.getHost() == null || def.getHost().isBlank())) {
                log.warn("IBM i server {} has no host configured; skipping connection pool", serverId);
                continue;
            }

            HikariConfig config = new HikariConfig();
            config.setPoolName("ibmi-" + serverId);
            config.setJdbcUrl(def.resolveJdbcUrl());
            config.setUsername(def.getUsername());
            config.setPassword(def.getPassword());
            config.setMaximumPoolSize(def.getPoolSize());

            if (!def.isMock()) {
                // Do not fail application startup when the IBM i host is unreachable
                // or not configured yet.
                config.setDriverClassName("com.ibm.as400.access.AS400JDBCDriver");
                config.setMinimumIdle(0);
                config.setInitializationFailTimeout(-1);
                config.setConnectionTimeout(10_000);
            }

            HikariDataSource pool = new HikariDataSource(config);
            pools.add(pool);

            if (def.isMock()) {
                initMockData(serverId, pool);
            }

            targets.put(serverId, pool);
            configured.add(serverId);
            log.info("Registered IBM i server {} (mock={}, url={})", serverId, def.isMock(), def.resolveJdbcUrl());
        }

        if (targets.isEmpty()) {
            throw new IllegalStateException("No IBM i servers configured under app.servers");
        }

        ServerRoutingDataSource routing = new ServerRoutingDataSource(configured);
        routing.setTargetDataSources(targets);
        routing.setDefaultTargetDataSource(targets.values().iterator().next());
        routing.afterPropertiesSet();
        return routing;
    }

    private void initMockData(String serverId, DataSource dataSource) {
        String location = "mock/" + serverId.toUpperCase() + ".sql";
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

    @PreDestroy
    public void closePools() {
        pools.forEach(HikariDataSource::close);
    }
}
