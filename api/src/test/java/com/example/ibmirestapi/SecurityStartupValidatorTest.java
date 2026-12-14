package com.example.ibmirestapi;

import com.example.ibmirestapi.config.AuditProperties;
import com.example.ibmirestapi.config.AuthProperties;
import com.example.ibmirestapi.config.ControlProperties;
import com.example.ibmirestapi.config.SecurityProperties;
import com.example.ibmirestapi.config.SecurityStartupValidator;
import com.example.ibmirestapi.config.ServerProperties;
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
        SecurityStartupValidator validator = validator(insecure());

        assertThat(validator.inspect()).isNotEmpty();
        assertThatCode(() -> validator.run(null)).doesNotThrowAnyException();
    }

    @Test
    void refusesToStartWhenStrictAndInsecure() {
        SecurityProperties properties = insecure();
        properties.setStrict(true);

        assertThatThrownBy(() -> validator(properties).run(null))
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

        SecurityStartupValidator validator = validator(properties);
        assertThat(validator.inspect()).isEmpty();
        assertThatCode(() -> validator.run(null)).doesNotThrowAnyException();
    }

    @Test
    void strictModeRefusesMockAuthAndH2Stores() {
        SecurityProperties properties = new SecurityProperties();
        properties.setStrict(true);
        properties.getJwt().setRsaPrivateKey("-----BEGIN PRIVATE KEY-----\nabc\n-----END PRIVATE KEY-----");
        properties.getJwt().setRsaPublicKey("-----BEGIN PUBLIC KEY-----\nabc\n-----END PUBLIC KEY-----");
        SecurityProperties.ClientDef client = new SecurityProperties.ClientDef();
        client.setId("ops");
        client.setSecret("$2a$10$abcdefghijklmnopqrstuv");
        properties.setClients(List.of(client));

        AuthProperties auth = new AuthProperties();
        auth.setMock(true);
        AuditProperties audit = new AuditProperties();   // defaults to H2
        ControlProperties control = new ControlProperties(); // defaults to H2

        SecurityStartupValidator validator = new SecurityStartupValidator(
                properties, new ServerProperties(), auth, audit, control);

        assertThatThrownBy(() -> validator.run(null))
                .isInstanceOf(IllegalStateException.class);
    }

    private SecurityStartupValidator validator(SecurityProperties properties) {
        AuthProperties auth = new AuthProperties();
        auth.setMock(false);
        AuditProperties audit = new AuditProperties();
        audit.setJdbcUrl("jdbc:as400://host");
        ControlProperties control = new ControlProperties();
        control.setJdbcUrl("jdbc:as400://host");
        return new SecurityStartupValidator(properties, new ServerProperties(), auth, audit, control);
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
