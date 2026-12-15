package com.example.ibmirestapi.security;

import com.nimbusds.jwt.SignedJWT;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import java.text.ParseException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Verifies a token with the public key selected by its JWS {@code kid} header.
 *
 * <p>A token signed with an unknown kid is rejected (which the resource server
 * turns into a 401). Tokens without a kid are treated as {@code default} so
 * tokens issued before key ids existed keep working.
 */
public class MultiKidJwtDecoder implements JwtDecoder {

    private final Map<String, JwtDecoder> decoders;
    private final String fallbackKid;

    public MultiKidJwtDecoder(Map<String, JwtDecoder> decoders, String fallbackKid) {
        this.decoders = Collections.unmodifiableMap(new LinkedHashMap<>(decoders));
        this.fallbackKid = fallbackKid;
    }

    @Override
    public Jwt decode(String token) throws JwtException {
        String kid = keyId(token);
        if (kid == null) {
            kid = fallbackKid;
        }
        JwtDecoder decoder = decoders.get(kid);
        if (decoder == null) {
            throw new BadJwtException("Unknown JWT key id: " + kid);
        }
        return decoder.decode(token);
    }

    private String keyId(String token) {
        try {
            return SignedJWT.parse(token).getHeader().getKeyID();
        } catch (ParseException ex) {
            throw new BadJwtException("Malformed JWT", ex);
        }
    }
}
