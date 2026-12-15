package com.example.ibmirestapi.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

import javax.sql.DataSource;

/**
 * Dedicated datasource for the control database (platform data), separate
 * from the business server pools and from the audit store.
 */
@Configuration
@RequiredArgsConstructor
public class ControlDataSourceConfig {

    private final ControlProperties controlProperties;

    @Bean(name = "controlDataSource")
    public DataSource controlDataSource() {
        HikariConfig config = new HikariConfig();
        config.setPoolName("control");
        config.setJdbcUrl(controlProperties.getJdbcUrl());
        config.setUsername(controlProperties.getUsername());
        config.setPassword(controlProperties.getPassword());
        config.setMaximumPoolSize(controlProperties.getPoolSize());

        if (!controlProperties.getJdbcUrl().startsWith("jdbc:h2")) {
            config.setDriverClassName("com.ibm.as400.access.AS400JDBCDriver");
            config.setMinimumIdle(0);
            config.setInitializationFailTimeout(-1);
            config.setConnectionTimeout(10_000);
        }
        return new HikariDataSource(config);
    }

    @Bean(name = "controlJdbcTemplate")
    public JdbcTemplate controlJdbcTemplate(@Qualifier("controlDataSource") DataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }

    /**
     * Transaction manager for writes to the control database. Annotate the
     * service methods with {@code @Transactional("controlTransactionManager")}.
     */
    @Bean(name = "controlTransactionManager")
    public DataSourceTransactionManager controlTransactionManager(
            @Qualifier("controlDataSource") DataSource dataSource) {
        return new DataSourceTransactionManager(dataSource);
    }
}
