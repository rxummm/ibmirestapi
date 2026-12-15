package com.example.ibmirestapi;

import com.example.ibmirestapi.audit.AuditEvent;
import com.example.ibmirestapi.audit.AuditService;
import com.example.ibmirestapi.config.AuditProperties;
import com.example.ibmirestapi.config.QueryProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The TOOL_NAME audit column: incremental DDL plus read-back through query/export.
 */
class AuditServiceToolNameTest {

    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:audit-tool-" + UUID.randomUUID()
                        + ";MODE=DB2;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=TRUE", "sa", "");
        jdbc = new JdbcTemplate(dataSource);
        // Table as created by an older release: no TOOL_NAME column.
        jdbc.execute("CREATE TABLE AUDIT_LOG ("
                + "ID VARCHAR(36) NOT NULL PRIMARY KEY,"
                + "EVENT_TIME TIMESTAMP NOT NULL,"
                + "EVENT_TYPE VARCHAR(40) NOT NULL,"
                + "CLIENT_ID VARCHAR(80),"
                + "SERVER_ID VARCHAR(20),"
                + "METHOD VARCHAR(10),"
                + "URI VARCHAR(255),"
                + "STATUS INT,"
                + "TRACE_ID VARCHAR(64),"
                + "DETAIL VARCHAR(500),"
                + "DURATION_MS BIGINT)");
    }

    @Test
    void addsToolNameColumnToAnExistingTable() {
        new AuditService(jdbc, new AuditProperties(), new QueryProperties()).init();

        List<String> columns = jdbc.queryForList(
                "SELECT COLUMN_NAME FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_NAME = 'AUDIT_LOG'",
                String.class);
        assertThat(columns).contains("TOOL_NAME");
    }

    @Test
    void recordsAndQueriesTheToolName() {
        AuditService auditService = new AuditService(jdbc, new AuditProperties(), new QueryProperties());
        auditService.init();

        auditService.record(AuditEvent.request("client", "US400CND", "GET", "/api/v1/orders",
                200, "trace-tool", "orders.list", null, 5));

        Map<String, Object> page = auditService.query(null, null, null, "trace-tool", 0, 10);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> content = (List<Map<String, Object>>) page.get("content");
        assertThat(content).hasSize(1);
        assertThat(content.get(0).get("TOOL_NAME")).isEqualTo("orders.list");
    }

    @Test
    void exportContainsTheToolName() {
        AuditService auditService = new AuditService(jdbc, new AuditProperties(), new QueryProperties());
        auditService.init();

        auditService.record(AuditEvent.request("client", "US400CND", "GET", "/api/v1/orders",
                200, "trace-export", "orders.export", null, 5));

        AuditService.ExportResult export = auditService.export(null, null, null, "trace-export");
        assertThat(export.getRows()).hasSize(1);
        assertThat(export.getRows().get(0).get("TOOL_NAME")).isEqualTo("orders.export");
    }

    @Test
    void toolNameIsTruncatedToFortyCharacters() {
        AuditEvent event = AuditEvent.request("client", null, "GET", "/api/v1/x", 200,
                null, "a".repeat(60), null, 0);

        assertThat(event.getToolName()).hasSize(40);
    }
}
