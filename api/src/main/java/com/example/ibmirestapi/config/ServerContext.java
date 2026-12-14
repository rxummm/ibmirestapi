package com.example.ibmirestapi.config;

/**
 * Holds the IBM i server selected for the current request.
 */
public final class ServerContext {

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private ServerContext() {
    }

    public static void set(String serverId) {
        CURRENT.set(serverId);
    }

    public static String get() {
        return CURRENT.get();
    }

    public static void clear() {
        CURRENT.remove();
    }
}
