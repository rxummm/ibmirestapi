package com.example.ibmirestapi.security;

import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory JWT revocation list keyed by the {@code jti} claim.
 *
 * <p>Used to invalidate refresh tokens after rotation or logout before their
 * natural expiry. Entries are dropped once the token has expired, so the map
 * cannot grow without bound. This is a single-instance store; a cluster needs
 * a shared store.
 */
@Service
public class TokenRevocationService {

    private static final Duration FALLBACK_RETENTION = Duration.ofHours(1);

    private final Map<String, Instant> revoked = new ConcurrentHashMap<>();

    public void revoke(String jti, Instant expiresAt) {
        if (jti == null) {
            return;
        }
        Instant until = expiresAt != null ? expiresAt : Instant.now().plus(FALLBACK_RETENTION);
        revoked.put(jti, until);
        purgeExpired();
    }

    public boolean isRevoked(String jti) {
        if (jti == null) {
            return false;
        }
        purgeExpired();
        Instant expiresAt = revoked.get(jti);
        return expiresAt != null && expiresAt.isAfter(Instant.now());
    }

    private void purgeExpired() {
        Instant now = Instant.now();
        revoked.entrySet().removeIf(entry -> !entry.getValue().isAfter(now));
    }
}
