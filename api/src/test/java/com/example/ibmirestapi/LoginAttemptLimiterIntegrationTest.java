package com.example.ibmirestapi;

import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.security.AttemptLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The shared limiter stores failures in the control table LOGIN_ATTEMPT.
 */
@SpringBootTest
@AutoConfigureMockMvc
class LoginAttemptLimiterIntegrationTest {

    @Autowired
    private AttemptLimiter attemptLimiter;

    @Autowired
    private JdbcTemplate controlJdbcTemplate;

    @Test
    void sharedStoreBlocksAfterFiveFailuresAndResetClearsIt() {
        String subject = "it-limit:" + UUID.randomUUID();
        try {
            for (int i = 0; i < 5; i++) {
                attemptLimiter.recordFailure(subject);
            }

            assertThatThrownBy(() -> attemptLimiter.check(subject))
                    .isInstanceOf(ApiException.class)
                    .satisfies(e -> assertThat(((ApiException) e).getErrorCode())
                            .isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS));
            assertThat(count(subject)).isEqualTo(5);
        } finally {
            attemptLimiter.reset(subject);
        }

        assertThat(count(subject)).isZero();
        assertThatCode(() -> attemptLimiter.check(subject)).doesNotThrowAnyException();
    }

    @Test
    void memoryFallbackStillLimitsWithoutADatabase() {
        AttemptLimiter memoryOnly = new AttemptLimiter(null);
        String subject = "it-memory:" + UUID.randomUUID();
        for (int i = 0; i < 5; i++) {
            memoryOnly.recordFailure(subject);
        }
        assertThatThrownBy(() -> memoryOnly.check(subject))
                .isInstanceOf(ApiException.class);
        memoryOnly.reset(subject);
        assertThatCode(() -> memoryOnly.check(subject)).doesNotThrowAnyException();
    }

    private int count(String subject) {
        Integer count = controlJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM LOGIN_ATTEMPT WHERE SUBJECT = ?", Integer.class, subject);
        return count == null ? 0 : count;
    }
}
