package com.example.ibmirestapi;

import com.example.ibmirestapi.monitoring.SimpleAlertEvaluator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Boundary cases of the pure error-rate threshold logic.
 */
class SimpleAlertEvaluatorTest {

    private static final int MIN_REQUESTS = 10;
    private static final double THRESHOLD = 0.05;

    @Test
    void doesNotAlertBelowMinRequests() {
        // 100% errors, but only 9 requests.
        assertThat(SimpleAlertEvaluator.shouldAlert(9, 9, MIN_REQUESTS, THRESHOLD)).isFalse();
    }

    @Test
    void doesNotAlertWhenRateEqualsThreshold() {
        // 5 / 100 is exactly the 5% threshold: only "greater than" alerts.
        assertThat(SimpleAlertEvaluator.shouldAlert(100, 5, MIN_REQUESTS, THRESHOLD)).isFalse();
    }

    @Test
    void alertsWhenRateExceedsThreshold() {
        assertThat(SimpleAlertEvaluator.shouldAlert(100, 6, MIN_REQUESTS, THRESHOLD)).isTrue();
    }

    @Test
    void alertsOnHundredPercentErrors() {
        assertThat(SimpleAlertEvaluator.shouldAlert(10, 10, MIN_REQUESTS, THRESHOLD)).isTrue();
        assertThat(SimpleAlertEvaluator.errorRate(10, 10)).isEqualTo(1.0);
    }

    @Test
    void alertsAtExactlyMinRequestsWhenOverThreshold() {
        assertThat(SimpleAlertEvaluator.shouldAlert(10, 1, MIN_REQUESTS, THRESHOLD)).isTrue();
    }

    @Test
    void noRequestsMeansNoAlertAndZeroRate() {
        assertThat(SimpleAlertEvaluator.errorRate(0, 0)).isZero();
        assertThat(SimpleAlertEvaluator.shouldAlert(0, 0, 0, THRESHOLD)).isFalse();
    }

    @Test
    void computesTheErrorRate() {
        assertThat(SimpleAlertEvaluator.errorRate(4, 3)).isCloseTo(0.75, within(1e-9));
        assertThat(SimpleAlertEvaluator.errorRate(10, 0)).isZero();
    }
}
