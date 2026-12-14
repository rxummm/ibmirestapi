package com.example.ibmirestapi.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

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
        private Duration ttl = Duration.ofMinutes(30);
        private String rsaPrivateKey;
        private String rsaPublicKey;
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
