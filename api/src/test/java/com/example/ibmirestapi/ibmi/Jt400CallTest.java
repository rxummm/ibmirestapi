package com.example.ibmirestapi.ibmi;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class Jt400CallTest {

    @AfterEach
    void resetThreshold() {
        Jt400Call.configure(1000);
    }

    @Test
    void callReturnsTheActionResult() {
        assertThat(Jt400Call.call("op", "S1", () -> "ok")).isEqualTo("ok");
    }

    @Test
    void callPropagatesRuntimeFailures() {
        IllegalStateException failure = new IllegalStateException("boom");

        assertThatThrownBy(() -> Jt400Call.call("op", "S1", () -> {
            throw failure;
        })).isSameAs(failure);
    }

    @Test
    void callCheckedReturnsTheActionResult() throws Exception {
        assertThat(Jt400Call.callChecked("op", "S1", () -> 42)).isEqualTo(42);
    }

    @Test
    void callCheckedPropagatesCheckedFailures() {
        assertThatThrownBy(() -> Jt400Call.callChecked("op", "S1", () -> {
            throw new IOException("disk");
        })).isInstanceOf(IOException.class);
    }

    @Test
    void zeroThresholdDisablesSlowLogging() {
        Jt400Call.configure(0);

        assertThat(Jt400Call.call("op", "S1", () -> "ok")).isEqualTo("ok");
    }
}
