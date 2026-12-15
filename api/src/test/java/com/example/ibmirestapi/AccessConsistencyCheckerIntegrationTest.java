package com.example.ibmirestapi;

import com.example.ibmirestapi.control.AccessConsistencyChecker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Access-control startup inspection against the real control schema.
 */
@SpringBootTest
class AccessConsistencyCheckerIntegrationTest {

    @Autowired
    private AccessConsistencyChecker checker;

    @Autowired
    @Qualifier("controlJdbcTemplate")
    private JdbcTemplate controlJdbcTemplate;

    @BeforeEach
    void setUp() {
        clean();
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    private void clean() {
        controlJdbcTemplate.update("DELETE FROM ACCESS_APPROVER");
        controlJdbcTemplate.update("DELETE FROM ACCESS_REQUEST");
        controlJdbcTemplate.update("DELETE FROM ACCESS_GRANT");
        controlJdbcTemplate.update("DELETE FROM MENU WHERE UPPER(MENU_KEY) LIKE 'TEST.CONSISTENCY.%'");
    }

    @Test
    void reportsOrphanGrantsUnknownGroupsStaleRequestsAndSingleApprover() {
        controlJdbcTemplate.update(
                "INSERT INTO ACCESS_GRANT (ID, SUBJECT_TYPE, SUBJECT_ID, MENU_KEY, CAP, SOURCE, STATUS)"
                        + " VALUES ('g-orphan', 'USER', 'USER1', 'NO.SUCH.MENU', 'USE', 'ADMIN', 'ACTIVE')");
        controlJdbcTemplate.update(
                "INSERT INTO ACCESS_GRANT (ID, SUBJECT_TYPE, SUBJECT_ID, MENU_KEY, CAP, SOURCE, STATUS)"
                        + " VALUES ('g-group', 'GROUP', 'GRPUNKNOWN', 'core.home', 'VIEW', 'ADMIN', 'ACTIVE')");
        controlJdbcTemplate.update(
                "INSERT INTO ACCESS_APPROVER (ID, SCOPE_TYPE, SCOPE_ID, USERNAME, ENABLED)"
                        + " VALUES ('a-group', 'GROUP', 'GRPX', 'ADMIN1', 'Y')");
        controlJdbcTemplate.update(
                "INSERT INTO ACCESS_REQUEST (ID, USERNAME, SERVER_ID, MENU_KEY, REASON, STATUS, CREATED_AT)"
                        + " VALUES ('r-stale', 'USER1', 'US400CND', 'core.data', 'stale', 'PENDING', ?)",
                Timestamp.from(Instant.now().minus(10, ChronoUnit.DAYS)));

        AccessConsistencyChecker.Report report = checker.inspect();

        assertThat(report.getWarnings())
                .anyMatch(warning -> warning.contains("NO.SUCH.MENU"))
                .anyMatch(warning -> warning.contains("GRPUNKNOWN"))
                .anyMatch(warning -> warning.contains("r-stale"))
                .anyMatch(warning -> warning.contains("GRPX") && warning.contains("no backup"))
                .anyMatch(warning -> warning.contains("WORK menu has no applicable approver"));
        assertThat(report.getErrors()).isEmpty();
    }

    @Test
    void refusesStartupOnParentChildZoneMismatch() {
        controlJdbcTemplate.update(
                "INSERT INTO MENU (MENU_KEY, PARENT_KEY, TITLE_KEY, ZONE, ENABLED)"
                        + " VALUES ('test.consistency.parent', NULL, 'parent', 'WORK', 'Y')");
        controlJdbcTemplate.update(
                "INSERT INTO MENU (MENU_KEY, PARENT_KEY, TITLE_KEY, ZONE, ENABLED)"
                        + " VALUES ('test.consistency.child', 'test.consistency.parent', 'child', 'PUBLIC', 'Y')");

        AccessConsistencyChecker.Report report = checker.inspect();
        assertThat(report.getErrors())
                .anyMatch(error -> error.contains("test.consistency.parent")
                        && error.contains("test.consistency.child"));

        assertThatThrownBy(() -> checker.run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ACCESS CONSISTENCY");
    }
}
