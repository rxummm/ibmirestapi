package com.example.ibmirestapi.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Data
@Component
@ConfigurationProperties(prefix = "app.security")
public class SecurityProperties {

    /**
     * When true, startup is refused if the security posture check finds
     * placeholder client secrets or a missing JWT RSA key pair.
     */
    private boolean strict;

    private Jwt jwt = new Jwt();
    /**
     * Replaced as a whole when the control database is reloaded, so readers
     * always see a complete registry.
     */
    private volatile List<ClientDef> clients = new ArrayList<>();

    @Data
    public static class Jwt {
        private String issuer = "ibmirestapi";
        private String audience = "ibmi-api";
        /** Lifetime of an access token. */
        private Duration ttl = Duration.ofMinutes(30);
        /** Lifetime of a refresh token. */
        private Duration refreshTtl = Duration.ofDays(7);
        private String rsaPrivateKey;
        private String rsaPublicKey;
        /**
         * Key id used to sign new tokens. Defaults to the first configured key
         * (or {@code default} for the legacy single-key configuration).
         */
        private String activeKid;
        /**
         * Kid to RSA key pair registry. An entry with both a private and a
         * public PEM key is used directly; a kid without PEM keys is loaded
         * from (or generated into) the key store.
         */
        private Map<String, KeyDef> keys = new LinkedHashMap<>();
        /**
         * File that holds the generated RSA key pairs. When set (and no explicit
         * PEM keys are configured) the keys are reused across restarts.
         */
        private String keyStore;
    }

    @Data
    public static class KeyDef {
        private String privateKey;
        private String publicKey;
    }

    @Data
    public static class ClientDef {
        private String id;
        @lombok.ToString.Exclude
        private String secret;
        private List<String> scopes = new ArrayList<>();
        private List<String> servers = new ArrayList<>();
    }
}
