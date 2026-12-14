package com.example.ibmirestapi.security;

import com.example.ibmirestapi.config.SecurityProperties;
import com.example.ibmirestapi.config.AuthProperties;
import com.example.ibmirestapi.config.ServerProperties;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.web.dto.UserLoginResponse;
import com.example.ibmirestapi.web.dto.UserPasswordChangeRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
    private final IbmAuthenticator ibmAuthenticator;
    private final TokenService tokenService;
    private final AttemptLimiter attemptLimiter;

    public UserLoginResponse login(String serverId, String username, char[] password) {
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

        List<String> scopes = new ArrayList<>();
        scopes.add("ibmi.read");
        if (server.getCapabilities().contains("orders")) {
            scopes.add("orders.read");
            List<String> groups = authProperties.getUserGroups().getOrDefault(user, List.of());
            boolean canWrite = groups.stream().anyMatch(authProperties.getWriteGroups()::contains);
            if (canWrite) {
                scopes.add("orders.write");
            }
        }
        if (server.getCapabilities().contains("customers")) {
            scopes.add("customers.read");
        }
        if (server.getCapabilities().contains("calendar")) {
            scopes.add("calendar.read");
            List<String> groups = authProperties.getUserGroups().getOrDefault(user, List.of());
            if (groups.stream().anyMatch(authProperties.getWriteGroups()::contains)) {
                scopes.add("calendar.write");
            }
        }

        Duration ttl = securityProperties.getJwt().getTtl();
        String token = tokenService.encodeToken(
                user,
                scopes,
                List.of(serverId),
                ttl,
                Map.of("type", "user", "auth_server", serverId));

        log.info("audit user-login user={} server={} result=success", user, serverId);
        return new UserLoginResponse(token, "Bearer", ttl.toSeconds(), user, serverId, String.join(" ", scopes));
    }

    public Map<String, Object> me(Jwt jwt) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("username", jwt.getSubject());
        result.put("serverId", jwt.getClaimAsString("auth_server"));
        result.put("servers", jwt.getClaimAsStringList("servers"));
        result.put("scope", jwt.getClaimAsString("scope"));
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
