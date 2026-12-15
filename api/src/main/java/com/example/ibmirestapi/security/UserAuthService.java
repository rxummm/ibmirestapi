package com.example.ibmirestapi.security;

import com.example.ibmirestapi.config.SecurityProperties;
import com.example.ibmirestapi.config.AuthProperties;
import com.example.ibmirestapi.config.ServerProperties;
import com.example.ibmirestapi.service.MenuService;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.web.dto.UserLoginResponse;
import com.example.ibmirestapi.web.dto.UserPasswordChangeRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * User-facing identity: login for ordinary IBM i users, and self-service
 * password change under the user's own JWT.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserAuthService {

    private final ServerProperties serverProperties;
    private final SecurityProperties securityProperties;
    private final AuthProperties authProperties;
    private final GroupResolver groupResolver;
    private final MenuService menuService;
    private final IbmAuthenticator ibmAuthenticator;
    private final TokenService tokenService;
    private final JwtDecoder jwtDecoder;
    private final TokenRevocationService tokenRevocationService;
    private final AttemptLimiter attemptLimiter;
    private final MfaService mfaService;

    public UserLoginResponse login(String serverId, String username, char[] password, String otp) {
        ServerProperties.ServerDef server = serverProperties.getServers().get(serverId);
        if (server == null) {
            throw new ApiException(ErrorCode.SERVER_NOT_FOUND, "Unknown server: " + serverId);
        }

        String user = username == null ? "" : username.trim().toUpperCase();
        if (user.isEmpty() || password == null || password.length == 0) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "用户名或密码不正确");
        }

        String key = "user-login:" + serverId + ":" + user;
        attemptLimiter.check(key);
        try {
            ibmAuthenticator.authenticate(serverId, user, password);
        } catch (ApiException e) {
            attemptLimiter.recordFailure(key);
            log.warn("audit user-login user={} server={} result=failure", user, serverId);
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "用户名或密码不正确");
        }
        attemptLimiter.reset(key);

        if (mfaService.isEnabled(user)) {
            if (!StringUtils.hasText(otp)) {
                log.warn("audit user-login user={} server={} result=mfa-required", user, serverId);
                throw new ApiException(ErrorCode.MFA_REQUIRED, "请输入动态验证码");
            }
            if (!mfaService.verifyCode(user, otp)) {
                attemptLimiter.recordFailure(key);
                log.warn("audit user-login user={} server={} result=mfa-failure", user, serverId);
                throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "动态验证码不正确");
            }
        }

        UserLoginResponse response = issueUserToken(user, serverId, server);
        log.info("audit user-login user={} server={} result=success", user, serverId);
        return response;
    }

    /**
     * Recomputes scopes/permissions for an authenticated user and issues a
     * fresh token (new jti, new expiry). Used by login and by the portal's
     * sliding-renewal refresh endpoint, so a menu-permission change takes
     * effect at the next renewal.
     */
    private UserLoginResponse issueUserToken(String user, String serverId,
                                             ServerProperties.ServerDef server) {
        // 菜单授权决定登录 scope：level=2（可用）才授予对应模块权限。
        // ACL 未配置时 levelsFor 回退为全部可用，行为与以前一致。
        Map<String, Integer> levels = menuService.levelsFor(serverId, user);

        List<String> scopes = new ArrayList<>();
        scopes.add("ibmi.read");
        List<String> groups = groupsOf(serverId, user);
        boolean canWrite = groups.stream().anyMatch(authProperties.getWriteGroups()::contains);

        if (server.getCapabilities().contains("orders")
                && levels.getOrDefault("orders.list", 0) >= 2) {
            scopes.add("orders.read");
            if (canWrite) {
                scopes.add("orders.write");
            }
        }
        if (server.getCapabilities().contains("customers")
                && levels.getOrDefault("customers.list", 0) >= 2) {
            scopes.add("customers.read");
        }
        if (server.getCapabilities().contains("calendar")
                && levels.getOrDefault("calendar.manage", 0) >= 2) {
            scopes.add("calendar.read");
            if (canWrite) {
                scopes.add("calendar.write");
            }
        }

        Set<String> writeRequiredMenus = menuService.writeRequiredMenus();
        List<String> permissions = permissionsFrom(levels, canWrite, writeRequiredMenus);
        Map<String, List<String>> perms = permissionsByServer(
                user, serverId, levels, canWrite, writeRequiredMenus, permissions);

        SecurityProperties.Jwt jwtProperties = securityProperties.getJwt();
        Duration ttl = jwtProperties.getTtl();
        String token = tokenService.encodeToken(
                user,
                scopes,
                new ArrayList<>(serverProperties.getServers().keySet()),
                ttl,
                Map.of("type", "user", "auth_server", serverId,
                        "permissions", permissions, "perms", perms));

        Duration refreshTtl = jwtProperties.getRefreshTtl();
        String refreshToken = tokenService.encodeToken(
                user,
                scopes,
                new ArrayList<>(serverProperties.getServers().keySet()),
                refreshTtl,
                Map.of("type", "refresh", "auth_server", serverId));

        return new UserLoginResponse(token, "Bearer", ttl.toSeconds(), user, serverId,
                String.join(" ", scopes), permissions, refreshToken, refreshTtl.toSeconds());
    }

    /**
     * Permissions per server, carried in the {@code perms} claim. The legacy
     * flat {@code permissions} claim stays for clients that do not know it.
     */
    private Map<String, List<String>> permissionsByServer(String user, String authServer,
            Map<String, Integer> authLevels, boolean authCanWrite, Set<String> writeRequiredMenus,
            List<String> globalPermissions) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        // Group resolution may connect to each IBM i server; resolve each once per login.
        Map<String, List<String>> groupCache = new HashMap<>();
        for (String serverId : serverProperties.getServers().keySet()) {
            Map<String, Integer> levels;
            boolean canWrite;
            if (serverId.equals(authServer)) {
                levels = authLevels;
                canWrite = authCanWrite;
            } else {
                levels = menuService.levelsFor(serverId, user);
                List<String> groups = groupCache.computeIfAbsent(serverId, id -> groupsOf(id, user));
                canWrite = groups.stream().anyMatch(authProperties.getWriteGroups()::contains);
            }
            List<String> serverPermissions = permissionsFrom(levels, canWrite, writeRequiredMenus);
            // Only keep overrides: servers equal to the global list fall back to it,
            // which keeps the token small (the common case has no per-server grants).
            if (!serverPermissions.equals(globalPermissions)) {
                result.put(serverId, serverPermissions);
            }
        }
        return result;
    }

    private List<String> permissionsFrom(Map<String, Integer> levels, boolean canWrite,
                                         Set<String> writeRequiredMenus) {
        return levels.entrySet().stream()
                .filter(entry -> entry.getValue() >= 2)
                .map(Map.Entry::getKey)
                // 未配置 ACL 时，“全部可用”的兜底不应绕过写权限的组限制。
                .filter(permission -> !writeRequiredMenus.contains(permission.toUpperCase())
                        || canWrite || menuService.aclConfigured())
                .collect(Collectors.toList());
    }

    private List<String> groupsOf(String serverId, String user) {
        try {
            return groupResolver.groupsOf(serverId, user);
        } catch (RuntimeException e) {
            log.warn("Group resolution failed for {} on {}; continuing without groups: {}",
                    user, serverId, e.getMessage());
            return List.of();
        }
    }

    /**
     * Exchanges a refresh token for a new access token and a rotated refresh
     * token. The presented refresh token is revoked, so it cannot be reused.
     */
    public UserLoginResponse refreshToken(String rawToken) {
        Jwt jwt = decode(rawToken);
        if (!"refresh".equals(jwt.getClaimAsString("type"))) {
            log.warn("audit user-refresh-token result=failure reason=not_a_refresh_token");
            throw new ApiException(ErrorCode.UNAUTHORIZED, "Refresh token required");
        }
        String user = jwt.getSubject();
        String serverId = jwt.getClaimAsString("auth_server");
        ServerProperties.ServerDef server = serverId == null
                ? null : serverProperties.getServers().get(serverId);
        if (server == null || user == null) {
            log.warn("audit user-refresh-token result=failure reason=invalid_token");
            throw new ApiException(ErrorCode.UNAUTHORIZED, "Token cannot be refreshed");
        }

        tokenRevocationService.revoke(jwt.getId(), jwt.getExpiresAt());
        UserLoginResponse response = issueUserToken(user, serverId, server);
        log.info("audit user-refresh-token user={} server={} result=success", user, serverId);
        return response;
    }

    /** Revokes whatever tokens the client presents on logout. */
    public void logout(String bearerToken, String refreshToken) {
        revokeQuietly(bearerToken);
        revokeQuietly(refreshToken);
    }

    private void revokeQuietly(String token) {
        if (!StringUtils.hasText(token)) {
            return;
        }
        try {
            Jwt jwt = jwtDecoder.decode(token);
            tokenRevocationService.revoke(jwt.getId(), jwt.getExpiresAt());
        } catch (JwtException | IllegalArgumentException ex) {
            log.debug("Ignoring an invalid token on logout: {}", ex.getMessage());
        }
    }

    private Jwt decode(String rawToken) {
        if (!StringUtils.hasText(rawToken)) {
            throw new ApiException(ErrorCode.UNAUTHORIZED, "Refresh token required");
        }
        try {
            return jwtDecoder.decode(rawToken);
        } catch (JwtException ex) {
            throw new ApiException(ErrorCode.UNAUTHORIZED, "Token cannot be refreshed");
        }
    }

    /**
     * Sliding renewal for the portal session cookie: only a user token
     * (claim {@code type=user}) can be refreshed. A new token is issued with
     * freshly computed permissions.
     */
    public UserLoginResponse refresh(Jwt jwt) {
        String type = jwt.getClaimAsString("type");
        String serverId = jwt.getClaimAsString("auth_server");
        String user = jwt.getSubject();
        if (!"user".equals(type) || serverId == null || user == null) {
            log.warn("audit user-refresh result=failure reason=invalid_token");
            throw new ApiException(ErrorCode.UNAUTHORIZED, "Token cannot be refreshed");
        }

        ServerProperties.ServerDef server = serverProperties.getServers().get(serverId);
        if (server == null) {
            throw new ApiException(ErrorCode.SERVER_NOT_FOUND, "Unknown server: " + serverId);
        }

        UserLoginResponse response = issueUserToken(user, serverId, server);
        log.info("audit user-refresh user={} server={} result=success", user, serverId);
        return response;
    }

    public Map<String, Object> me(Jwt jwt) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("username", jwt.getSubject());
        result.put("serverId", jwt.getClaimAsString("auth_server"));
        result.put("servers", jwt.getClaimAsStringList("servers"));
        result.put("scope", jwt.getClaimAsString("scope"));
        result.put("permissions", jwt.getClaimAsStringList("permissions"));
        result.put("expiresAt", jwt.getExpiresAt());
        return result;
    }

    public void changePassword(UserPasswordChangeRequest request, Jwt jwt) {
        String serverId = jwt.getClaimAsString("auth_server");
        String user = jwt.getSubject();
        if (serverId == null || user == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Token is missing server or user");
        }
        if (request.getNewPassword() == null || request.getNewPassword().length == 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "新密码不能为空");
        }
        if (request.getConfirmPassword() == null
                || !Arrays.equals(request.getNewPassword(), request.getConfirmPassword())) {
            throw new ApiException(ErrorCode.PASSWORD_MISMATCH, "两次输入的新密码不一致");
        }

        String key = "user-pwd:" + serverId + ":" + user;
        attemptLimiter.check(key);
        try {
            if (request.getCurrentPassword() == null || request.getCurrentPassword().length == 0) {
                // No current password: rely on the authenticated session and the
                // configured *SECADM reset account (same mechanism as admin reset).
                ibmAuthenticator.resetPassword(serverId, user, request.getNewPassword());
            } else {
                ibmAuthenticator.changePassword(
                        serverId, user, request.getCurrentPassword(), request.getNewPassword());
            }
        } catch (ApiException e) {
            attemptLimiter.recordFailure(key);
            log.warn("audit user-password-change user={} server={} result=failure code={}",
                    user, serverId, e.getErrorCode().getCode());
            throw e;
        }
        attemptLimiter.reset(key);
        log.info("audit user-password-change user={} server={} result=success", user, serverId);
    }
}
