package com.example.ibmirestapi.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.control")
public class ControlProperties {

    /**
     * Control database: server/client registries, menus, grants, requests,
     * approvers, notifications, login attempts. Defaults to the same H2 as
     * the audit store in development; production points it at a Db2 for i
     * library (set currentSchema in the JDBC URL).
     */
    private String jdbcUrl = "jdbc:h2:mem:audit;MODE=DB2;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=TRUE";
    private String username = "sa";
    private String password = "";
    private int poolSize = 2;

    /**
     * Location of the versioned control-schema migrations. Scripts are named
     * {@code V<number>__<description>.sql} and applied in version order; each
     * applied version is recorded in {@code SCHEMA_VERSION}.
     */
    private String migrationLocation = "classpath:db/control";
}
