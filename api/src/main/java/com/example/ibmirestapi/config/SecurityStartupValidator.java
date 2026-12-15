package com.example.ibmirestapi.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Startup check for production-unsafe security defaults.
 *
 * <p>Placeholder/plaintext client secrets and an unconfigured JWT RSA key pair
 * are always logged as loud warnings. With {@code app.security.strict=true}
 * (recommended in production) startup is refused instead.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SecurityStartupValidator implements ApplicationRunner {

    private static final Pattern BCRYPT = Pattern.compile("^\\$2[aby]?\\$.+");

    private final SecurityProperties securityProperties;
    private final ServerProperties serverProperties;
    private final AuthProperties authProperties;
    private final AuditProperties auditProperties;
    private final ControlProperties controlProperties;

    @Override
    public void run(ApplicationArguments args) {
        List<String> problems = inspect();
        if (problems.isEmpty()) {
            return;
        }
        problems.forEach(problem -> log.warn("SECURITY WARNING: {}", problem));
        if (securityProperties.isStrict()) {
            throw new IllegalStateException(
                    "Refusing to start because app.security.strict=true and the security configuration is unsafe: "
                            + problems);
        }
        log.warn("SECURITY: {} issue(s) found. Set app.security.strict=true to refuse startup in production.",
                problems.size());
    }

    /**
     * @return human-readable problems; empty when the posture is production-ready.
     */
    public List<String> inspect() {
        List<String> problems = new ArrayList<>();

        if (authProperties.isMock()) {
            problems.add("IBM i authentication is mocked (app.auth.mock=true); set it to false in production");
        }
        serverProperties.getServers().forEach((serverId, def) -> {
            if (def.isMock()) {
                problems.add("Server '" + serverId + "' uses mock data (app.servers.*.mock=true)");
            }
        });
        if (isH2(auditProperties.getJdbcUrl())) {
            problems.add("Audit store points at H2 (app.audit.jdbc-url); use a persistent database");
        }
        if (isH2(controlProperties.getJdbcUrl())) {
            problems.add("Control store points at H2 (app.control.jdbc-url); use a persistent database");
        }

        SecurityProperties.Jwt jwt = securityProperties.getJwt();
        boolean hasKeyStore = jwt != null && StringUtils.hasText(jwt.getKeyStore());
        boolean hasKeyRing = jwt != null && jwt.getKeys() != null && jwt.getKeys().values().stream()
                .anyMatch(def -> def != null
                        && StringUtils.hasText(def.getPrivateKey())
                        && StringUtils.hasText(def.getPublicKey()));
        boolean missingKey = jwt == null
                || (!hasKeyStore && !hasKeyRing
                    && (!StringUtils.hasText(jwt.getRsaPrivateKey())
                        || !StringUtils.hasText(jwt.getRsaPublicKey())));
        if (missingKey) {
            problems.add("JWT RSA key pair is not configured (app.security.jwt.rsa-private-key / rsa-public-key):"
                    + " an ephemeral key is generated at startup, so every restart invalidates all tokens");
        }

        List<SecurityProperties.ClientDef> clients = securityProperties.getClients();
        if (clients == null || clients.isEmpty()) {
            problems.add("No API clients are configured (app.security.clients)");
            return problems;
        }
        for (SecurityProperties.ClientDef client : clients) {
            String id = StringUtils.hasText(client.getId()) ? client.getId() : "<unknown>";
            String secret = client.getSecret();
            if (!StringUtils.hasText(secret)) {
                problems.add("Client '" + id + "' has no secret configured");
            } else if (!BCRYPT.matcher(secret).matches()) {
                problems.add("Client '" + id + "' uses a plaintext or placeholder secret;"
                        + " provide a strong secret via environment variable"
                        + " (the control database stores a BCrypt hash)");
            }
        }
        return problems;
    }

    private boolean isH2(String url) {
        return url != null && url.startsWith("jdbc:h2");
    }
}
