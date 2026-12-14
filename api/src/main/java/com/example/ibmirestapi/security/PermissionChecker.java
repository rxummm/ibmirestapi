package com.example.ibmirestapi.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Method-security permission checker, used as {@code @PreAuthorize("@perm.can('orders.delete')")}.
 *
 * <p>Permissions are carried in the JWT ({@code permissions} claim), computed at
 * login time from the menu ACL. "*" means every permission (admin tokens).
 */
@Component("perm")
public class PermissionChecker {

    public boolean can(String permission) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken)) {
            return false;
        }
        Jwt jwt = ((JwtAuthenticationToken) authentication).getToken();
        List<String> permissions = jwt.getClaimAsStringList("permissions");
        return permissions != null
                && (permissions.contains("*") || permissions.contains(permission));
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
