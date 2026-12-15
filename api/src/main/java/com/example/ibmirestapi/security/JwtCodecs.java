package com.example.ibmirestapi.security;

import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import java.security.KeyPair;
import java.security.interfaces.RSAPublicKey;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the JWT encoder/decoder for a {@link JwtKeyRing}.
 */
public final class JwtCodecs {

    private JwtCodecs() {
    }

    /** Signs with the key selected by the {@code kid} of the JWS header. */
    public static JwtEncoder encoder(JwtKeyRing keyRing) {
        List<JWK> jwks = new ArrayList<>();
        keyRing.getKeys().forEach((kid, keyPair) -> jwks.add(jwk(kid, keyPair)));
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(jwks)));
    }

    /** Verifies with the public key matching the token's kid. */
    public static JwtDecoder decoder(JwtKeyRing keyRing, String issuer, String audience,
                                    TokenRevocationService revocationService) {
        Map<String, JwtDecoder> decoders = new LinkedHashMap<>();
        keyRing.getKeys().forEach((kid, keyPair) -> {
            NimbusJwtDecoder decoder =
                    NimbusJwtDecoder.withPublicKey((RSAPublicKey) keyPair.getPublic()).build();
            decoder.setJwtValidator(validator(issuer, audience, revocationService));
            decoders.put(kid, decoder);
        });
        return new MultiKidJwtDecoder(decoders, JwtKeyRing.DEFAULT_KID);
    }

    public static OAuth2TokenValidator<Jwt> validator(String issuer, String audience,
                                                     TokenRevocationService revocationService) {
        OAuth2TokenValidator<Jwt> withIssuer = JwtValidators.createDefaultWithIssuer(issuer);
        OAuth2TokenValidator<Jwt> withAudience = jwt -> {
            List<String> audiences = jwt.getAudience();
            if (audiences == null || !audiences.contains(audience)) {
                return OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "Required audience is missing", null));
            }
            return OAuth2TokenValidatorResult.success();
        };
        OAuth2TokenValidator<Jwt> notRevoked = jwt -> {
            if (revocationService.isRevoked(jwt.getId())) {
                return OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "Token has been revoked", null));
            }
            return OAuth2TokenValidatorResult.success();
        };
        return new DelegatingOAuth2TokenValidator<>(withIssuer, withAudience, notRevoked);
    }

    private static JWK jwk(String kid, KeyPair keyPair) {
        return new RSAKey.Builder((RSAPublicKey) keyPair.getPublic())
                .privateKey(keyPair.getPrivate())
                .keyID(kid)
                .build();
    }
}
