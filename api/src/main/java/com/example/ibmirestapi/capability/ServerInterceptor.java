package com.example.ibmirestapi.capability;

import com.example.ibmirestapi.audit.AuditEvent;
import com.example.ibmirestapi.audit.AuditService;
import com.example.ibmirestapi.config.ServerContext;
import com.example.ibmirestapi.config.ServerProperties;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.web.TraceFilter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class ServerInterceptor implements HandlerInterceptor {

    private static final String SERVER_ID = "serverId";

    private final ServerProperties serverProperties;
    private final AuditService auditService;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        ServerContext.clear();
        request.setAttribute("ibmiStartTime", System.currentTimeMillis());
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }

        // Administration endpoints manage the registry itself (and are guarded
        // by @PreAuthorize); a {serverId} there is not an IBM i connection to
        // resolve against the in-memory registry.
        if (request.getRequestURI().startsWith("/api/v1/admin/")) {
            return true;
        }

        String serverId = resolveServerId(request);
        if (serverId == null) {
            return true;
        }

        ServerProperties.ServerDef server = serverProperties.getServers().get(serverId);
        if (server == null) {
            throw new ApiException(ErrorCode.SERVER_NOT_FOUND, "Unknown server: " + serverId);
        }

        checkServerAccess(serverId);

        HandlerMethod handlerMethod = (HandlerMethod) handler;
        RequiresCapability capability = handlerMethod.getMethodAnnotation(RequiresCapability.class);
        if (capability == null) {
            capability = handlerMethod.getBeanType().getAnnotation(RequiresCapability.class);
        }
        if (capability != null && !server.getCapabilities().contains(capability.value())) {
            throw new ApiException(ErrorCode.MODULE_NOT_ENABLED_ON_SERVER,
                    "Module '" + capability.value() + "' is not enabled on server " + serverId);
        }

        ServerContext.set(serverId);
        request.setAttribute("ibmiServerId", serverId);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        String serverId = (String) request.getAttribute("ibmiServerId");
        Object start = request.getAttribute("ibmiStartTime");
        long duration = start == null ? 0 : System.currentTimeMillis() - (Long) start;
        String uri = request.getRequestURI();

        String toolName = (String) request.getAttribute(TraceFilter.MCP_TOOL_ATTRIBUTE);

        if (uri.startsWith("/api/v1/")) {
            String detail = ex == null ? null : ex.getClass().getSimpleName() + ": " + ex.getMessage();
            auditService.record(AuditEvent.request(
                    clientId(), serverId, request.getMethod(), uri,
                    response.getStatus(), MDC.get("traceId"), toolName, detail, duration));
        }

        if (serverId != null) {
            log.info("audit server={} method={} uri={} status={} client={} tool={} durationMs={}",
                    serverId, request.getMethod(), uri, response.getStatus(), clientId(), toolName, duration);
        }
        ServerContext.clear();
    }

    @SuppressWarnings("unchecked")
    private String resolveServerId(HttpServletRequest request) {
        Object attribute = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (attribute instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, String> variables = (Map<String, String>) attribute;
            return variables.get(SERVER_ID);
        }
        return null;
    }

    private void checkServerAccess(String serverId) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken)) {
            return;
        }
        Jwt jwt = ((JwtAuthenticationToken) authentication).getToken();
        List<String> allowed = jwt.getClaimAsStringList("servers");
        boolean admin = hasScope(jwt, "ibmi.admin");
        if (!admin && (allowed == null || !allowed.contains(serverId))) {
            throw new ApiException(ErrorCode.SERVER_FORBIDDEN, "Client is not allowed to access server " + serverId);
        }
    }

    private boolean hasScope(Jwt jwt, String scope) {
        String scopes = jwt.getClaimAsString("scope");
        return scopes != null && Arrays.asList(scopes.split(" ")).contains(scope);
    }

    private String clientId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null ? "anonymous" : authentication.getName();
    }
}
