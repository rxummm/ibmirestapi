package com.example.ibmirestapi.web;

import com.example.ibmirestapi.control.AccessEpochService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;

/**
 * Rejects tokens issued under an outdated permission epoch.
 *
 * <p>User tokens embed the menu permissions resolved at login and the epoch
 * they were issued under ({@code pepoch}). After any ACCESS_GRANT / MENU
 * change the epoch moves on and business-API requests with an old token get
 * a 401 so the user logs in again. Self-service endpoints (menus, access
 * requests, notifications, ...) always read the live ACL and are exempt, as
 * are admin tokens whose permissions are not ACL-derived.
 */
@RequiredArgsConstructor
public class PermissionEpochFilter extends OncePerRequestFilter {

    private static final String MESSAGE = "权限已变更，请重新登录";

    private static final List<String> EXEMPT_PREFIXES = List.of(
            "/api/v1/admin/",
            "/api/v1/auth/",
            "/api/v1/user/auth/",
            "/api/v1/user/menus",
            "/api/v1/user/access/",
            "/api/v1/user/notifications",
            "/api/v1/user/preferences",
            "/api/v1/user/mfa/",
            "/actuator/",
            "/v3/",
            "/swagger-ui");

    private final AccessEpochService accessEpochService;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (isEnforced(request) && isOutdated()) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"code\":\"UNAUTHORIZED\",\"message\":\"" + MESSAGE + "\"}");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private boolean isEnforced(HttpServletRequest request) {
        String path = request.getRequestURI();
        return EXEMPT_PREFIXES.stream().noneMatch(path::startsWith);
    }

    private boolean isOutdated() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken)) {
            return false;
        }
        Jwt jwt = ((JwtAuthenticationToken) authentication).getToken();
        if ("admin".equals(jwt.getClaimAsString("type"))) {
            return false;
        }
        Object pepoch = jwt.getClaim("pepoch");
        if (!(pepoch instanceof Number)) {
            // Tokens minted before the epoch existed keep working until expiry.
            return false;
        }
        return ((Number) pepoch).longValue() != accessEpochService.currentEpoch();
    }
}
