package com.example.ibmirestapi.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

/**
 * Dedicated datasource for the audit log (control database), separate from
 * the per-server business datasources.
 */
@Configuration
@RequiredArgsConstructor
public class AuditDataSourceConfig {

    private final AuditProperties auditProperties;

    @Bean(name = "auditDataSource")
    public DataSource auditDataSource() {
        HikariConfig config = new HikariConfig();
        config.setPoolName("audit");
        config.setJdbcUrl(auditProperties.getJdbcUrl());
        config.setUsername(auditProperties.getUsername());
        config.setPassword(auditProperties.getPassword());
        config.setMaximumPoolSize(auditProperties.getPoolSize());

        if (!auditProperties.getJdbcUrl().startsWith("jdbc:h2")) {
            config.setDriverClassName("com.ibm.as400.access.AS400JDBCDriver");
            config.setMinimumIdle(0);
            config.setInitializationFailTimeout(-1);
            config.setConnectionTimeout(10_000);
        }
        return new HikariDataSource(config);
    }

    @Bean(name = "auditJdbcTemplate")
    public JdbcTemplate auditJdbcTemplate(@Qualifier("auditDataSource") DataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }
}
