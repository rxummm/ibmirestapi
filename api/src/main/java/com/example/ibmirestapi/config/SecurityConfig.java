package com.example.ibmirestapi.config;

import com.example.ibmirestapi.control.AccessEpochService;
import com.example.ibmirestapi.security.JwtCodecs;
import com.example.ibmirestapi.security.JwtKeyRing;
import com.example.ibmirestapi.security.JwtKeyStore;
import com.example.ibmirestapi.security.TokenRevocationService;
import com.example.ibmirestapi.web.IdempotencyFilter;
import com.example.ibmirestapi.web.PermissionEpochFilter;
import com.example.ibmirestapi.web.RateLimitFilter;
import com.example.ibmirestapi.web.TokenTypeFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.util.StringUtils;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final SecurityProperties securityProperties;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * Builds the key ring from explicit PEM keys, the legacy single key pair or
     * the persisted key store. Every configured kid stays valid for
     * verification; only the active kid signs new tokens.
     */
    @Bean
    public JwtKeyRing jwtKeyRing() throws Exception {
        SecurityProperties.Jwt jwt = securityProperties.getJwt();
        Map<String, KeyPair> keys = new LinkedHashMap<>();

        if (jwt.getKeys() != null) {
            jwt.getKeys().forEach((kid, def) -> {
                if (def != null
                        && StringUtils.hasText(def.getPrivateKey())
                        && StringUtils.hasText(def.getPublicKey())) {
                    keys.put(kid, keyPair(def.getPrivateKey(), def.getPublicKey()));
                }
            });
        }
        if (keys.isEmpty()
                && StringUtils.hasText(jwt.getRsaPrivateKey())
                && StringUtils.hasText(jwt.getRsaPublicKey())) {
            keys.put(JwtKeyRing.DEFAULT_KID, keyPair(jwt.getRsaPrivateKey(), jwt.getRsaPublicKey()));
        }

        JwtKeyStore store = new JwtKeyStore();
        if (keys.isEmpty() && StringUtils.hasText(jwt.getKeyStore())) {
            String location = jwt.getKeyStore().trim();
            Path path = Paths.get(location);
            Map<String, KeyPair> stored = Files.exists(path) ? store.readAll(path) : new LinkedHashMap<>();
            String kid = StringUtils.hasText(jwt.getActiveKid())
                    ? jwt.getActiveKid()
                    : stored.isEmpty() ? JwtKeyRing.DEFAULT_KID : stored.keySet().iterator().next();
            if (!stored.containsKey(kid)) {
                store.loadOrCreate(location, kid);
                stored = store.readAll(path);
            }
            keys.putAll(stored);
        }
        if (keys.isEmpty()) {
            String kid = StringUtils.hasText(jwt.getActiveKid())
                    ? jwt.getActiveKid() : JwtKeyRing.DEFAULT_KID;
            keys.put(kid, store.generate());
        }

        String activeKid = StringUtils.hasText(jwt.getActiveKid())
                ? jwt.getActiveKid() : keys.keySet().iterator().next();
        if (!keys.containsKey(activeKid)) {
            throw new IllegalStateException(
                    "app.security.jwt.active-kid=" + activeKid + " has no configured key");
        }
        return new JwtKeyRing(activeKid, keys);
    }

    private KeyPair keyPair(String privatePem, String publicPem) {
        try {
            KeyFactory factory = KeyFactory.getInstance("RSA");
            PrivateKey privateKey = factory.generatePrivate(new PKCS8EncodedKeySpec(decodePem(privatePem)));
            PublicKey publicKey = factory.generatePublic(new X509EncodedKeySpec(decodePem(publicPem)));
            return new KeyPair(publicKey, privateKey);
        } catch (Exception ex) {
            throw new IllegalStateException("Invalid JWT RSA key pair", ex);
        }
    }

    private byte[] decodePem(String pem) {
        String content = pem
                .replaceAll("-----BEGIN (.*)-----", "")
                .replaceAll("-----END (.*)-----", "")
                .replaceAll("\\s", "");
        return Base64.getDecoder().decode(content);
    }

    @Bean
    public JwtDecoder jwtDecoder(JwtKeyRing keyRing, TokenRevocationService revocationService) {
        SecurityProperties.Jwt jwt = securityProperties.getJwt();
        return JwtCodecs.decoder(keyRing, jwt.getIssuer(), jwt.getAudience(), revocationService);
    }

    @Bean
    public JwtEncoder jwtEncoder(JwtKeyRing keyRing) {
        return JwtCodecs.encoder(keyRing);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   AccessEpochService accessEpochService,
                                                   RateLimitProperties rateLimitProperties,
                                                   @Qualifier("controlJdbcTemplate") JdbcTemplate controlJdbcTemplate)
            throws Exception {
        http
                .cors().and()
                .csrf().disable()
                .httpBasic().disable()
                .formLogin().disable()
                .sessionManagement().sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                .and()
                .headers(headers -> headers
                        .frameOptions(frame -> frame.deny())
                        .contentTypeOptions(Customizer.withDefaults())
                        .httpStrictTransportSecurity(hsts -> hsts
                                .includeSubDomains(true)
                                .maxAgeInSeconds(31536000)
                                // HSTS is only meaningful (and only sent) over HTTPS.
                                .requestMatcher(request -> request.isSecure())))
                .authorizeHttpRequests(auth -> auth
                        .antMatchers("/api/v1/auth/token", "/api/v1/admin/auth/login",
                                "/api/v1/admin/auth/servers", "/api/v1/user/auth/login",
                                "/api/v1/user/auth/refresh-token", "/api/v1/user/auth/logout",
                                "/actuator/health",
                                "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt())
                // Run after the bearer token has been authenticated.
                .addFilterAfter(new TokenTypeFilter(), BearerTokenAuthenticationFilter.class)
                .addFilterAfter(new PermissionEpochFilter(accessEpochService), TokenTypeFilter.class)
                .addFilterAfter(new RateLimitFilter(rateLimitProperties), PermissionEpochFilter.class)
                .addFilterAfter(new IdempotencyFilter(controlJdbcTemplate), RateLimitFilter.class);
        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(CorsProperties corsProperties) {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        if (corsProperties.getAllowedOrigins() == null || corsProperties.getAllowedOrigins().isEmpty()) {
            // Same-origin only: no CORS mappings.
            return source;
        }
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(corsProperties.getAllowedOrigins());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }
}
