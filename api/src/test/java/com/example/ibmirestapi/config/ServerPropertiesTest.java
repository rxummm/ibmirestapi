package com.example.ibmirestapi.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ServerPropertiesTest {

    @Test
    void hostUrlHasNoSecureFlagByDefault() {
        ServerProperties.ServerDef server = new ServerProperties.ServerDef();
        server.setHost("ibmi.example.com");

        assertThat(server.resolveJdbcUrl())
                .isEqualTo("jdbc:as400://ibmi.example.com;prompt=false;translate binary=true");
    }

    @Test
    void secureAddsSecureFlagToGeneratedUrl() {
        ServerProperties.ServerDef server = new ServerProperties.ServerDef();
        server.setHost("ibmi.example.com");
        server.setSecure(true);

        assertThat(server.resolveJdbcUrl())
                .isEqualTo("jdbc:as400://ibmi.example.com;prompt=false;translate binary=true;secure=true");
    }

    @Test
    void secureAppendsToCustomUrlWithoutFlag() {
        ServerProperties.ServerDef server = new ServerProperties.ServerDef();
        server.setJdbcUrl("jdbc:as400://ibmi.example.com;prompt=false");
        server.setSecure(true);

        assertThat(server.resolveJdbcUrl())
                .isEqualTo("jdbc:as400://ibmi.example.com;prompt=false;secure=true");
    }

    @Test
    void secureDoesNotDuplicateExistingFlag() {
        ServerProperties.ServerDef server = new ServerProperties.ServerDef();
        server.setJdbcUrl("jdbc:as400://ibmi.example.com;secure=false");
        server.setSecure(true);

        assertThat(server.resolveJdbcUrl())
                .isEqualTo("jdbc:as400://ibmi.example.com;secure=false");
    }

    @Test
    void poolAndSslDefaultsMatchDocumentation() {
        ServerProperties.ServerDef server = new ServerProperties.ServerDef();

        assertThat(server.isSecure()).isFalse();
        assertThat(server.getConnectionTimeoutMs()).isEqualTo(10_000);
        assertThat(server.getIdleTimeoutMs()).isEqualTo(600_000);
        assertThat(server.getMaxLifetimeMs()).isEqualTo(1_800_000);
        assertThat(server.getLeakDetectionThresholdMs()).isZero();
    }

    @Test
    void poolAndSslValuesAreConfigurable() {
        ServerProperties.ServerDef server = new ServerProperties.ServerDef();
        server.setSecure(true);
        server.setConnectionTimeoutMs(5_000);
        server.setIdleTimeoutMs(60_000);
        server.setMaxLifetimeMs(120_000);
        server.setLeakDetectionThresholdMs(30_000);

        assertThat(server.isSecure()).isTrue();
        assertThat(server.getConnectionTimeoutMs()).isEqualTo(5_000);
        assertThat(server.getIdleTimeoutMs()).isEqualTo(60_000);
        assertThat(server.getMaxLifetimeMs()).isEqualTo(120_000);
        assertThat(server.getLeakDetectionThresholdMs()).isEqualTo(30_000);
    }
}
