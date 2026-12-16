package com.example.ibmirestapi.ibmi;

import lombok.extern.slf4j.Slf4j;

import java.util.concurrent.Callable;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Times jt400 calls and logs slow operations and failures.
 *
 * <p>Only the operation name, the server id, the duration and the exception
 * type are logged. Arguments, command parameters and exception messages are
 * never logged, so passwords and other sensitive values cannot leak into the
 * log.
 *
 * <p>The slow threshold comes from {@code app.jt400.slow-threshold-ms} and is
 * pushed here by {@link com.example.ibmirestapi.config.Jt400Properties}.
 */
@Slf4j
public final class Jt400Call {

    private static final long DEFAULT_SLOW_THRESHOLD_MS = 1000;

    private static volatile LongSupplier slowThresholdProvider = () -> DEFAULT_SLOW_THRESHOLD_MS;

    private Jt400Call() {
    }

    /** Sets the slow-call threshold; 0 or less disables slow-call logging. */
    public static void configure(long thresholdMs) {
        slowThresholdProvider = () -> thresholdMs;
    }

    /**
     * Sets a dynamic threshold source, used when the value comes from the
     * runtime settings table. The supplier is evaluated on every call.
     */
    public static void configure(LongSupplier thresholdProvider) {
        slowThresholdProvider = thresholdProvider == null
                ? () -> DEFAULT_SLOW_THRESHOLD_MS : thresholdProvider;
    }

    /**
     * Runs an action that does not throw checked exceptions.
     *
     * @param operation short name of the jt400 operation, for example {@code authenticate}
     * @param serverId registry key of the server
     * @param action the jt400 work
     * @param <T> result type
     * @return the action result
     */
    public static <T> T call(String operation, String serverId, Supplier<T> action) {
        long startNanos = System.nanoTime();
        try {
            T result = action.get();
            logIfSlow(operation, serverId, elapsedMs(startNanos));
            return result;
        } catch (RuntimeException e) {
            logFailure(operation, serverId, elapsedMs(startNanos), e);
            throw e;
        }
    }

    /**
     * Runs an action that may throw checked exceptions (jt400 APIs mostly do).
     *
     * @param operation short name of the jt400 operation
     * @param serverId registry key of the server
     * @param action the jt400 work
     * @param <T> result type
     * @return the action result
     * @throws Exception whatever the action throws, unchanged
     */
    public static <T> T callChecked(String operation, String serverId, Callable<T> action) throws Exception {
        long startNanos = System.nanoTime();
        try {
            T result = action.call();
            logIfSlow(operation, serverId, elapsedMs(startNanos));
            return result;
        } catch (Exception e) {
            logFailure(operation, serverId, elapsedMs(startNanos), e);
            throw e;
        }
    }

    private static long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    private static void logIfSlow(String operation, String serverId, long durationMs) {
        long threshold = slowThresholdProvider.getAsLong();
        if (threshold > 0 && durationMs > threshold) {
            log.warn("SLOW JT400 operation={} server={} durationMs={}",
                    operation, serverId, durationMs);
        }
    }

    private static void logFailure(String operation, String serverId, long durationMs, Exception e) {
        log.warn("JT400 operation failed operation={} server={} durationMs={} error={}",
                operation, serverId, durationMs, e.getClass().getSimpleName());
    }
}
