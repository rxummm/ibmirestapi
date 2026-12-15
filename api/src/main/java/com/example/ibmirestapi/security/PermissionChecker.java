package com.example.ibmirestapi.security;

import com.example.ibmirestapi.config.ServerContext;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Method-security permission checker, used as
 * {@code @PreAuthorize("@perm.can('orders.delete')")}.
 *
 * <p>Permissions are carried in the JWT, computed at login time from the menu
 * ACL. Per-server ACTION permissions live in the {@code perms} object
 * ({@code server -> [permission]}); the legacy flat {@code permissions} claim
 * is still used as a fallback. "*" means every permission (admin tokens).
 */
@Component("perm")
public class PermissionChecker {

    public boolean can(String permission) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken)) {
            return false;
        }
        Jwt jwt = ((JwtAuthenticationToken) authentication).getToken();

        String serverId = ServerContext.get();
        if (serverId == null) {
            serverId = jwt.getClaimAsString("auth_server");
        }
        Boolean scoped = scopedPermission(jwt, serverId, permission);
        if (scoped != null) {
            return scoped;
        }

        List<String> permissions = jwt.getClaimAsStringList("permissions");
        return contains(permissions, permission);
    }

    /**
     * @return true/false when the token has a per-server entry for the server,
     *         null when the legacy claim should be consulted instead
     */
    private Boolean scopedPermission(Jwt jwt, String serverId, String permission) {
        if (serverId == null) {
            return null;
        }
        Object claim = jwt.getClaim("perms");
        if (!(claim instanceof Map)) {
            return null;
        }
        Object entry = ((Map<?, ?>) claim).get(serverId);
        if (entry == null) {
            entry = ((Map<?, ?>) claim).entrySet().stream()
                    .filter(e -> e.getKey() != null && serverId.equalsIgnoreCase(String.valueOf(e.getKey())))
                    .map(Map.Entry::getValue)
                    .findFirst()
                    .orElse(null);
        }
        if (!(entry instanceof Collection)) {
            return null;
        }
        return contains((Collection<?>) entry, permission);
    }

    private boolean contains(Collection<?> permissions, String permission) {
        if (permissions == null) {
            return false;
        }
        for (Object value : permissions) {
            String candidate = String.valueOf(value);
            if ("*".equals(candidate) || candidate.equals(permission)) {
                return true;
            }
        }
        return false;
    }

    public boolean canAny(String... permissions) {
        for (String permission : permissions) {
            if (can(permission)) {
                return true;
            }
        }
        return false;
    }
}
