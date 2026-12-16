package com.example.ibmirestapi.config;

import com.example.ibmirestapi.control.SettingService;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.springframework.beans.factory.annotation.Autowired;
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

    /** Days to keep audit rows. 0 (default) disables cleanup. */
    private int retentionDays = 0;

    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private SettingService settingService;

    @Autowired
    public void setSettingService(SettingService settingService) {
        this.settingService = settingService;
    }

    /**
     * Effective retention: the control-database override when present,
     * otherwise the configured default. 0 still means "keep everything".
     */
    public int effectiveRetentionDays() {
        return settingService == null ? retentionDays
                : settingService.getInt(SettingService.AUDIT_RETENTION_DAYS, retentionDays);
    }
}
