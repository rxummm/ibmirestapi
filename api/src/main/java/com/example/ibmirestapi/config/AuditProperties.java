package com.example.ibmirestapi.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.audit")
public class AuditProperties {

    private boolean enabled = true;
    private String jdbcUrl = "jdbc:h2:mem:audit;MODE=DB2;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=TRUE";
    private String username = "sa";
    private String password = "";
    private int poolSize = 2;
}
