package com.example.ibmirestapi;

import com.example.ibmirestapi.audit.AuditService;
import com.example.ibmirestapi.config.AuditProperties;
import com.example.ibmirestapi.config.QueryProperties;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Audit retention cleanup, without a Spring context.
 */
class AuditRetentionTest {

    @Test
    void deletesRowsOlderThanRetention() {
        JdbcTemplate jdbc = jdbc();
        jdbc.execute("CREATE TABLE AUDIT_LOG (EVENT_TIME TIMESTAMP)");
        jdbc.update("INSERT INTO AUDIT_LOG VALUES (?)",
                Timestamp.valueOf(LocalDateTime.now().minusDays(60)));
        jdbc.update("INSERT INTO AUDIT_LOG VALUES (?)",
                Timestamp.valueOf(LocalDateTime.now().minusDays(1)));

        AuditProperties properties = new AuditProperties();
        properties.setRetentionDays(30);

        int deleted = new AuditService(jdbc, properties, new QueryProperties()).cleanupExpired();

        assertThat(deleted).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM AUDIT_LOG", Integer.class)).isEqualTo(1);
    }

    @Test
    void zeroRetentionKeepsRows() {
        JdbcTemplate jdbc = jdbc();
        jdbc.execute("CREATE TABLE AUDIT_LOG (EVENT_TIME TIMESTAMP)");
        jdbc.update("INSERT INTO AUDIT_LOG VALUES (?)",
                Timestamp.valueOf(LocalDateTime.now().minusDays(60)));

        AuditProperties properties = new AuditProperties();
        properties.setRetentionDays(0);

        assertThat(new AuditService(jdbc, properties, new QueryProperties()).cleanupExpired()).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM AUDIT_LOG", Integer.class)).isEqualTo(1);
    }

    private JdbcTemplate jdbc() {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:audit-retention-" + UUID.randomUUID()
                        + ";MODE=DB2;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=TRUE", "sa", "");
        return new JdbcTemplate(dataSource);
    }
}
