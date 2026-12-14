package com.example.ibmirestapi.capability;

import com.example.ibmirestapi.config.ServerContext;
import com.example.ibmirestapi.config.ServerProperties;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        ServerContext.clear();
        if (!(handler instanceof HandlerMethod)) {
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
        request.setAttribute("ibmiStartTime", System.currentTimeMillis());
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        Object serverId = request.getAttribute("ibmiServerId");
        if (serverId != null) {
            long duration = System.currentTimeMillis() - (Long) request.getAttribute("ibmiStartTime");
            log.info("audit server={} method={} uri={} status={} client={} durationMs={}",
                    serverId, request.getMethod(), request.getRequestURI(),
                    response.getStatus(), clientId(), duration);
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
