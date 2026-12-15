package com.example.ibmirestapi.control;

import com.example.ibmirestapi.config.ControlProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Versioned control-schema migrations, without a Spring context.
 */
class ControlSchemaMigrationTest {

    private DataSource dataSource;
    private JdbcTemplate jdbc;
    private DataSourceTransactionManager transactionManager;
    private ControlProperties properties;

    @BeforeEach
    void setUp() {
        dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:control-migration-" + UUID.randomUUID()
                        + ";MODE=DB2;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=TRUE", "sa", "");
        jdbc = new JdbcTemplate(dataSource);
        transactionManager = new DataSourceTransactionManager(dataSource);
        properties = new ControlProperties();
        properties.setMigrationLocation("classpath:db/control-test");
    }

    @Test
    void freshDatabaseAppliesAllMigrations() {
        service().init();

        assertThat(versions()).containsExactly(1, 2, 3);
        assertThat(columns("MIG_WIDGET")).contains("LABEL");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM MIG_WIDGET WHERE ID = 2", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void restartDoesNotReapplyMigrations() {
        service().init();
        service().init();

        assertThat(versions()).containsExactly(1, 2, 3);
        // V3 inserts ID 2; a second execution would violate the primary key.
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM MIG_WIDGET WHERE ID = 2", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void onlyTheMissingVersionIsReapplied() {
        service().init();
        jdbc.update("DELETE FROM SCHEMA_VERSION WHERE VERSION = 2");

        service().init();

        assertThat(versions()).containsExactly(1, 2, 3);
        // V3 was not executed again (its insert would have raised a duplicate key).
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM MIG_WIDGET WHERE ID = 2", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void legacyDatabaseIsBaselinedThenUpgraded() {
        properties.setMigrationLocation("classpath:db/control");
        runScript("db/control/V1__baseline.sql");

        service().init();

        assertThat(versions()).contains(1, 2);
        assertThat(columns("MENU")).contains("MENU_TYPE");
        assertThat(columns("ACCESS_REQUEST")).contains("REQUEST_TYPE");
    }

    @Test
    void legacyDatabaseWithExistingColumnsStillRecordsBothVersions() {
        properties.setMigrationLocation("classpath:db/control");
        runScript("db/control/V1__baseline.sql");
        runScript("db/control/V2__access_request_and_menu_type.sql");

        service().init();

        assertThat(versions()).contains(1, 2);
    }

    @Test
    void failingMigrationIsRolledBackAndNotRecorded() {
        properties.setMigrationLocation("classpath:db/control-test-fail");

        service().init();

        assertThat(versions()).containsExactly(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM MIG_FAIL", Integer.class)).isZero();
    }

    private ControlSchemaService service() {
        return new ControlSchemaService(jdbc, transactionManager,
                new AccessEpochService(jdbc), properties);
    }

    private List<Integer> versions() {
        return jdbc.queryForList("SELECT VERSION FROM SCHEMA_VERSION ORDER BY VERSION", Integer.class);
    }

    private List<String> columns(String table) {
        return jdbc.queryForList(
                "SELECT COLUMN_NAME FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_NAME = ?",
                String.class, table);
    }

    private void runScript(String path) {
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource(path));
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
