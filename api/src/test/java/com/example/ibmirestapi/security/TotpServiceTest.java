package com.example.ibmirestapi.security;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class TotpServiceTest {

    private final TotpService totp = new TotpService();

    @Test
    void matchesTheRfc6238Sha1Vectors() {
        String secret = totp.base32Encode("12345678901234567890".getBytes(StandardCharsets.US_ASCII));
        assertThat(secret).isEqualTo("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");

        // RFC 6238 test values, truncated to 6 digits.
        assertThat(totp.code(secret, 59)).isEqualTo("287082");
        assertThat(totp.code(secret, 1_111_111_109)).isEqualTo("081804");
        assertThat(totp.code(secret, 1_234_567_890)).isEqualTo("005924");
    }

    @Test
    void verifyAllowsOneStepOfClockDrift() {
        String secret = totp.generateSecret();
        long now = 1_700_000_000L;
        String code = totp.code(secret, now);

        assertThat(totp.verify(secret, code, now)).isTrue();
        assertThat(totp.verify(secret, code, now + 30)).isTrue();
        assertThat(totp.verify(secret, code, now - 30)).isTrue();
        assertThat(totp.verify(secret, code, now + 120)).isFalse();
        assertThat(totp.verify(secret, "abc", now)).isFalse();
        assertThat(totp.verify(secret, "12345", now)).isFalse();
        assertThat(totp.verify(secret, null, now)).isFalse();
    }

    @Test
    void base32RoundTripsArbitraryBytes() {
        byte[] data = new byte[]{0, 1, 2, (byte) 250, (byte) 255, 42};
        assertThat(totp.base32Decode(totp.base32Encode(data))).isEqualTo(data);
    }

    @Test
    void otpauthUrlDescribesTheEnrolment() {
        String url = totp.otpauthUrl("ibmirestapi", "USER1", "ABC234");
        assertThat(url).startsWith("otpauth://totp/ibmirestapi:USER1?secret=ABC234");
        assertThat(url).contains("issuer=ibmirestapi", "digits=6", "period=30", "algorithm=SHA1");
    }
}
