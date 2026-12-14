package com.example.ibmirestapi;

import com.example.ibmirestapi.config.SecurityProperties;
import com.example.ibmirestapi.config.SecurityStartupValidator;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Plain unit test for the startup security posture check (no Spring context).
 */
class SecurityStartupValidatorTest {

    @Test
    void warnsButStartsWhenNotStrict() {
        SecurityStartupValidator validator = new SecurityStartupValidator(insecure());

        assertThat(validator.inspect()).isNotEmpty();
        assertThatCode(() -> validator.run(null)).doesNotThrowAnyException();
    }

    @Test
    void refusesToStartWhenStrictAndInsecure() {
        SecurityProperties properties = insecure();
        properties.setStrict(true);

        assertThatThrownBy(() -> new SecurityStartupValidator(properties).run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.security.strict=true");
    }

    @Test
    void strictModeStartsWhenKeysAndHashedSecretsAreConfigured() {
        SecurityProperties properties = new SecurityProperties();
        properties.setStrict(true);
        properties.getJwt().setRsaPrivateKey("-----BEGIN PRIVATE KEY-----\nabc\n-----END PRIVATE KEY-----");
        properties.getJwt().setRsaPublicKey("-----BEGIN PUBLIC KEY-----\nabc\n-----END PUBLIC KEY-----");
        SecurityProperties.ClientDef client = new SecurityProperties.ClientDef();
        client.setId("ops");
        client.setSecret("$2a$10$abcdefghijklmnopqrstuv");
        properties.setClients(List.of(client));

        SecurityStartupValidator validator = new SecurityStartupValidator(properties);
        assertThat(validator.inspect()).isEmpty();
        assertThatCode(() -> validator.run(null)).doesNotThrowAnyException();
    }

    private SecurityProperties insecure() {
        SecurityProperties properties = new SecurityProperties();
        SecurityProperties.ClientDef client = new SecurityProperties.ClientDef();
        client.setId("ops");
        client.setSecret("change-me-iops");
        properties.setClients(List.of(client));
        return properties;
    }
}
