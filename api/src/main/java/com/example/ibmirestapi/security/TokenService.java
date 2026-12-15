package com.example.ibmirestapi.security;

import com.example.ibmirestapi.config.SecurityProperties;
import com.example.ibmirestapi.control.AccessEpochService;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TokenService {

    private final SecurityProperties securityProperties;
    private final JwtKeyRing keyRing;
    private final JwtEncoder jwtEncoder;
    private final PasswordEncoder passwordEncoder;
    private final AccessEpochService accessEpochService;

    public TokenResponse issue(String clientId, String clientSecret, String requestedScope) {
        SecurityProperties.ClientDef client = securityProperties.getClients().stream()
                .filter(c -> c.getId().equals(clientId))
                .findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_CLIENT, "Unknown client"));

        if (clientSecret == null || !matches(clientSecret, client.getSecret())) {
            throw new ApiException(ErrorCode.INVALID_CLIENT, "Invalid client credentials");
        }

        Set<String> scopes = resolveScopes(client, requestedScope);
        Duration ttl = securityProperties.getJwt().getTtl();
        String token = encodeToken(clientId, scopes, client.getServers(), ttl,
                Map.of("permissions", permissionsFor(scopes)));
        return new TokenResponse(token, "Bearer", ttl.toSeconds(), String.join(" ", scopes));
    }

    /**
     * Issues a signed JWT for any subject (used by service and admin tokens).
     */
    public String encodeToken(String subject, Collection<String> scopes, Collection<String> servers,
                              Duration ttl, Map<String, Object> extraClaims) {
        Instant now = Instant.now();
        JwtClaimsSet.Builder builder = JwtClaimsSet.builder()
                .issuer(securityProperties.getJwt().getIssuer())
                .audience(List.of(securityProperties.getJwt().getAudience()))
                .subject(subject)
                .issuedAt(now)
                .expiresAt(now.plus(ttl))
                .id(UUID.randomUUID().toString())
                .claim("scope", String.join(" ", scopes))
                .claim("servers", servers)
                // Permission epoch: invalidated as soon as a grant/menu changes.
                .claim("pepoch", accessEpochService.currentEpoch());
        extraClaims.forEach(builder::claim);
        JwsHeader.Builder headerBuilder = JwsHeader.with(SignatureAlgorithm.RS256);
        headerBuilder.keyId(keyRing.getActiveKid());
        JwsHeader header = headerBuilder.build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, builder.build())).getTokenValue();
    }

    /**
     * Transition mapping from OAuth scopes (client registration) to the
     * fine-grained permissions used by endpoint checks.
     */
    private List<String> permissionsFor(Set<String> scopes) {
        List<String> permissions = new ArrayList<>();
        if (scopes.contains("ibmi.admin")) {
            permissions.add("*");
        }
        if (scopes.contains("ibmi.read")) {
            permissions.add("core.home");
            permissions.add("core.data");
            permissions.add("core.query");
        }
        if (scopes.contains("orders.read")) {
            permissions.add("orders.list");
        }
        if (scopes.contains("orders.write")) {
            permissions.add("orders.edit");
            permissions.add("orders.delete");
            permissions.add("orders.export");
            permissions.add("orders.import");
        }
        if (scopes.contains("customers.read")) {
            permissions.add("customers.list");
        }
        if (scopes.contains("calendar.read")) {
            permissions.add("calendar.manage");
        }
        if (scopes.contains("calendar.write")) {
            permissions.add("calendar.sync");
            permissions.add("calendar.event");
        }
        return permissions;
    }

    private Set<String> resolveScopes(SecurityProperties.ClientDef client, String requested) {
        if (requested == null || requested.isBlank()) {
            return new LinkedHashSet<>(client.getScopes());
        }
        Set<String> result = new LinkedHashSet<>();
        for (String scope : requested.trim().split("\\s+")) {
            if (!client.getScopes().contains(scope)) {
                throw new ApiException(ErrorCode.INVALID_SCOPE, "Client is not allowed scope: " + scope);
            }
            result.add(scope);
        }
        return result;
    }

    private boolean matches(String raw, String stored) {
        if (stored == null) {
            return false;
        }
        if (stored.startsWith("$2")) {
            return passwordEncoder.matches(raw, stored);
        }
        return MessageDigest.isEqual(raw.getBytes(StandardCharsets.UTF_8), stored.getBytes(StandardCharsets.UTF_8));
    }
}
