package com.example.ibmirestapi;

import com.example.ibmirestapi.config.AuthProperties;
import com.example.ibmirestapi.control.AccessConsistencyChecker;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * When the control database is unavailable the startup check may only warn.
 */
class AccessConsistencyCheckerUnitTest {

    @Test
    void controlDatabaseUnavailableOnlyWarns() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        when(jdbcTemplate.queryForList(anyString()))
                .thenThrow(new DataAccessResourceFailureException("control down"));

        AccessConsistencyChecker checker =
                new AccessConsistencyChecker(jdbcTemplate, new AuthProperties());

        assertThatCode(() -> checker.run(null)).doesNotThrowAnyException();
    }
}
