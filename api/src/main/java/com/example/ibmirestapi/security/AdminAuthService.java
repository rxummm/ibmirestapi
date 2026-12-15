package com.example.ibmirestapi.security;

import com.example.ibmirestapi.config.AdminProperties;
import com.example.ibmirestapi.config.ServerProperties;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.web.dto.AdminLoginResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminAuthService {

    private final ServerProperties serverProperties;
    private final AdminProperties adminProperties;
    private final IbmAuthenticator ibmAuthenticator;
    private final TokenService tokenService;
    private final AttemptLimiter attemptLimiter;

    public AdminLoginResponse login(String serverId, String username, char[] password) {
        if (serverProperties.getServers().get(serverId) == null) {
            throw new ApiException(ErrorCode.SERVER_NOT_FOUND, "Unknown server: " + serverId);
        }

        String user = username == null ? "" : username.trim().toUpperCase();
        if (user.isEmpty() || password == null || password.length == 0) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "用户名或密码不正确");
        }

        String key = "login:" + serverId + ":" + user;
        attemptLimiter.check(key);

        try {
            ibmAuthenticator.authenticate(serverId, user, password);
        } catch (ApiException e) {
            attemptLimiter.recordFailure(key);
            log.warn("audit admin-login user={} server={} result=failure", user, serverId);
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "用户名或密码不正确");
        }
        attemptLimiter.reset(key);

        AdminLoginResponse response = issueAdminToken(user, serverId);
        log.info("audit admin-login user={} server={} result=success", user, serverId);
        return response;
    }

    /**
     * Reissues an admin token from an authenticated admin JWT: same subject,
     * fresh jti/expiry/permission epoch, full permissions and every registered
     * server. Used by {@code POST /api/v1/admin/auth/refresh}.
     */
    public AdminLoginResponse refresh(Jwt jwt) {
        String user = jwt.getSubject();
        String serverId = jwt.getClaimAsString("auth_server");
        if (!"admin".equals(jwt.getClaimAsString("type")) || user == null || serverId == null) {
            log.warn("audit admin-refresh result=failure reason=invalid_token");
            throw new ApiException(ErrorCode.UNAUTHORIZED, "Admin token required");
        }

        AdminLoginResponse response = issueAdminToken(user, serverId);
        log.info("audit admin-refresh user={} server={} result=success", user, serverId);
        return response;
    }

    private AdminLoginResponse issueAdminToken(String user, String serverId) {
        Duration ttl = adminProperties.getJwtTtl();
        List<String> scopes = List.of("ibmi.admin", "ibmi.read");
        List<String> servers = new ArrayList<>(serverProperties.getServers().keySet());
        String token = tokenService.encodeToken(
                user,
                scopes,
                servers,
                ttl,
                Map.of("type", "admin", "auth_server", serverId, "permissions", List.of("*")));
        return new AdminLoginResponse(token, "Bearer", ttl.toSeconds(), user, serverId, String.join(" ", scopes));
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
}
