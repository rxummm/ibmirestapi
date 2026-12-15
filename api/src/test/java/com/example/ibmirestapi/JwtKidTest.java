package com.example.ibmirestapi;

import com.example.ibmirestapi.config.SecurityProperties;
import com.example.ibmirestapi.control.AccessEpochService;
import com.example.ibmirestapi.security.JwtCodecs;
import com.example.ibmirestapi.security.JwtKeyRing;
import com.example.ibmirestapi.security.JwtKeyStore;
import com.example.ibmirestapi.security.TokenRevocationService;
import com.example.ibmirestapi.security.TokenService;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtException;

import java.security.KeyPair;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Multi-key behaviour: several kids are valid at the same time, the active kid
 * signs, and rotating the active kid keeps older tokens verifiable.
 */
class JwtKidTest {

    private SecurityProperties properties;
    private KeyPair k1;
    private KeyPair k2;
    private JwtDecoder decoder;

    @BeforeEach
    void setUp() throws Exception {
        JwtKeyStore store = new JwtKeyStore();
        k1 = store.generate();
        k2 = store.generate();

        properties = new SecurityProperties();
        Map<String, KeyPair> keys = new LinkedHashMap<>();
        keys.put("k1", k1);
        keys.put("k2", k2);
        JwtKeyRing ring = new JwtKeyRing("k1", keys);
        decoder = JwtCodecs.decoder(ring, properties.getJwt().getIssuer(),
                properties.getJwt().getAudience(), new TokenRevocationService());
    }

    @Test
    void bothKidsAreValidAtTheSameTime() throws Exception {
        String first = tokenService("k1").encodeToken(
                "USER1", List.of("ibmi.read"), List.of("US400CND"),
                Duration.ofMinutes(5), Map.of("type", "user"));
        String second = tokenService("k2").encodeToken(
                "USER1", List.of("ibmi.read"), List.of("US400CND"),
                Duration.ofMinutes(5), Map.of("type", "user"));

        assertThat(kid(first)).isEqualTo("k1");
        assertThat(kid(second)).isEqualTo("k2");
        assertThat(decoder.decode(first).getSubject()).isEqualTo("USER1");
        assertThat(decoder.decode(second).getSubject()).isEqualTo("USER1");
    }

    @Test
    void oldTokenStillVerifiesAfterSwitchingActiveKid() throws Exception {
        String beforeSwitch = tokenService("k1").encodeToken(
                "USER1", List.of("ibmi.read"), List.of("US400CND"),
                Duration.ofMinutes(5), Map.of("type", "user"));

        // The deployment rotates to k2; the decoder keeps both public keys.
        String afterSwitch = tokenService("k2").encodeToken(
                "USER1", List.of("ibmi.read"), List.of("US400CND"),
                Duration.ofMinutes(5), Map.of("type", "user"));

        assertThat(kid(afterSwitch)).isEqualTo("k2");
        assertThat(decoder.decode(beforeSwitch).getSubject()).isEqualTo("USER1");
        assertThat(decoder.decode(afterSwitch).getSubject()).isEqualTo("USER1");
    }

    @Test
    void unknownKidIsRejected() throws Exception {
        KeyPair unknown = new JwtKeyStore().generate();
        Map<String, KeyPair> keys = new LinkedHashMap<>();
        keys.put("unknown", unknown);
        JwtEncoder encoder = JwtCodecs.encoder(new JwtKeyRing("unknown", keys));
        TokenService service = new TokenService(properties, new JwtKeyRing("unknown", keys), encoder,
                mock(PasswordEncoder.class), epoch());
        String token = service.encodeToken(
                "USER1", List.of(), List.of(), Duration.ofMinutes(5), Map.of("type", "user"));

        assertThat(kid(token)).isEqualTo("unknown");
        assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);
    }

    private TokenService tokenService(String activeKid) {
        Map<String, KeyPair> keys = new LinkedHashMap<>();
        keys.put("k1", k1);
        keys.put("k2", k2);
        JwtKeyRing ring = new JwtKeyRing(activeKid, keys);
        JwtEncoder encoder = JwtCodecs.encoder(ring);
        return new TokenService(properties, ring, encoder, mock(PasswordEncoder.class), epoch());
    }

    private AccessEpochService epoch() {
        AccessEpochService epoch = mock(AccessEpochService.class);
        when(epoch.currentEpoch()).thenReturn(1L);
        return epoch;
    }

    private String kid(String token) throws Exception {
        return SignedJWT.parse(token).getHeader().getKeyID();
    }
}
