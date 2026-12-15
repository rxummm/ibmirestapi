package com.example.ibmirestapi.monitoring;

/**
 * Pure threshold logic for the in-app error-rate alert, kept free of
 * infrastructure so it can be unit tested directly.
 */
public final class SimpleAlertEvaluator {

    private SimpleAlertEvaluator() {
    }

    /** 5xx share of the requests in the window; 0 when there are no requests. */
    public static double errorRate(long requests, long errors) {
        return requests <= 0 ? 0.0 : (double) errors / requests;
    }

    /**
     * Alerts only when there are enough requests and the 5xx share is strictly
     * above the threshold (a ratio exactly at the threshold does not alert).
     */
    public static boolean shouldAlert(long requests, long errors, int minRequests, double threshold) {
        return requests >= minRequests && errorRate(requests, errors) > threshold;
    }
}
