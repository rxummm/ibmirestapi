package com.example.ibmirestapi.security;

import java.util.List;

/**
 * Resolves the IBM i group profiles a user belongs to. Implementations are
 * selected by {@code app.auth.mock}: the mock resolver reads the configured
 * map, the jt400 resolver asks the IBM i system.
 */
public interface GroupResolver {

    /**
     * @param serverId IBM i server to ask; may be null outside a server request
     * @param user     IBM i user profile
     * @return group profile names (possibly empty, never null)
     */
    List<String> groupsOf(String serverId, String user);
}
