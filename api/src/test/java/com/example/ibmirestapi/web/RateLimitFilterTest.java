package com.example.ibmirestapi.web;

import com.example.ibmirestapi.config.RateLimitProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitFilterTest {

    @Test
    void allowsUpToTheLimitAndSlidesTheWindow() {
        RateLimitFilter filter = new RateLimitFilter(new RateLimitProperties());
        long now = 1_000_000L;

        assertThat(filter.allow("client-a", 2, now)).isTrue();
        assertThat(filter.allow("client-a", 2, now + 1)).isTrue();
        assertThat(filter.allow("client-a", 2, now + 2)).isFalse();

        // Other clients keep their own window.
        assertThat(filter.allow("client-b", 2, now + 2)).isTrue();

        // Once the first requests leave the one-minute window, capacity returns.
        assertThat(filter.allow("client-a", 2, now + 60_001)).isTrue();
        assertThat(filter.allow("client-a", 2, now + 60_002)).isTrue();
        assertThat(filter.allow("client-a", 2, now + 60_003)).isFalse();
    }
}
