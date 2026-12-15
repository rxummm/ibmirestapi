package com.example.ibmirestapi.control;

import java.util.Map;

/**
 * Interprets the server scope of an ACCESS_GRANT row (方案 C).
 *
 * <p>MENU rows are global: menu visibility does not depend on the server.
 * ACTION rows (buttons such as {@code orders.delete}) apply to their
 * SERVER_ID, where the empty string means every server.
 */
public final class GrantScope {

    public static final String ALL_SERVERS = "";

    private GrantScope() {
    }

    public static boolean isAction(Map<String, Object> grant) {
        Object type = grant.get("MENU_TYPE");
        return type != null && "ACTION".equalsIgnoreCase(String.valueOf(type));
    }

    /**
     * @param grant    a grant row carrying MENU_TYPE and SERVER_ID
     * @param serverId current server; null means "no server context" and does
     *                 not filter ACTION grants
     */
    public static boolean appliesToServer(Map<String, Object> grant, String serverId) {
        if (!isAction(grant) || serverId == null || serverId.trim().isEmpty()) {
            return true;
        }
        String grantServer = server(grant);
        return grantServer.isEmpty() || grantServer.equalsIgnoreCase(serverId.trim());
    }

    public static String server(Map<String, Object> grant) {
        Object value = grant.get("SERVER_ID");
        return value == null ? ALL_SERVERS : String.valueOf(value).trim();
    }
}
