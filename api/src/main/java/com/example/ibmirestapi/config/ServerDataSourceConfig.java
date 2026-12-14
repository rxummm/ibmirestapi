package com.example.ibmirestapi.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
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
import java.util.List;
import java.util.Map;

@Slf4j
@Configuration
@RequiredArgsConstructor
public class ServerDataSourceConfig {

    private final ServerProperties serverProperties;
    private final List<HikariDataSource> pools = new ArrayList<>();

    @Bean
    @Primary
    public DataSource dataSource() {
        Map<Object, Object> targets = new LinkedHashMap<>();
        for (Map.Entry<String, ServerProperties.ServerDef> entry : serverProperties.getServers().entrySet()) {
            String serverId = entry.getKey();
            ServerProperties.ServerDef def = entry.getValue();

            HikariConfig config = new HikariConfig();
            config.setPoolName("ibmi-" + serverId);
            config.setJdbcUrl(def.resolveJdbcUrl());
            config.setUsername(def.getUsername());
            config.setPassword(def.getPassword());
            config.setMaximumPoolSize(def.getPoolSize());

            if (!def.isMock()) {
                // Do not fail application startup when the IBM i host is unreachable.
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
            log.info("Registered IBM i server {} (mock={}, url={})", serverId, def.isMock(), def.resolveJdbcUrl());
        }

        if (targets.isEmpty()) {
            throw new IllegalStateException("No IBM i servers configured under app.servers");
        }

        ServerRoutingDataSource routing = new ServerRoutingDataSource();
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
