package com.example.ibmirestapi.ibmi;

import com.example.ibmirestapi.config.ServerProperties;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.ibm.as400.access.AS400;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IbmConnectionFactoryTest {

    private static final String HOST = "ibmi.example.com";

    private static ServerProperties serversWith(String id, String host, String username, String password) {
        ServerProperties servers = new ServerProperties();
        ServerProperties.ServerDef server = new ServerProperties.ServerDef();
        server.setHost(host);
        server.setUsername(username);
        server.setPassword(password);
        servers.getServers().put(id, server);
        return servers;
    }

    @Test
    void openRejectsUnknownServer() {
        IbmConnectionFactory factory = new IbmConnectionFactory(new ServerProperties());

        assertThatThrownBy(() -> factory.open("UNKNOWN"))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SERVER_NOT_FOUND));
    }

    @Test
    void openRejectsServerWithoutHost() {
        IbmConnectionFactory factory = new IbmConnectionFactory(serversWith("S1", "  ", "APPUSER", "secret"));

        assertThatThrownBy(() -> factory.open("S1"))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_REQUEST));
    }

    @Test
    void openAsRejectsUnknownServer() {
        IbmConnectionFactory factory = new IbmConnectionFactory(new ServerProperties());

        assertThatThrownBy(() -> factory.openAs("UNKNOWN", "USER1", "secret"))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SERVER_NOT_FOUND));
    }

    @Test
    void openUsesRegistryAccount() {
        IbmConnectionFactory factory = new IbmConnectionFactory(serversWith("S1", HOST, "APPUSER", "secret"));

        AS400 system = factory.open("S1");

        assertThat(system.getSystemName()).isEqualTo(HOST);
        assertThat(system.getUserId()).isEqualTo("APPUSER");
    }

    @Test
    void openWithRegistryEntryWithoutUsernameUsesHostOnly() {
        IbmConnectionFactory factory = new IbmConnectionFactory(serversWith("S1", HOST, null, null));

        AS400 system = factory.open("S1");

        assertThat(system.getSystemName()).isEqualTo(HOST);
    }

    @Test
    void openAsUsesExplicitAccount() {
        IbmConnectionFactory factory = new IbmConnectionFactory(serversWith("S1", HOST, "APPUSER", "secret"));

        AS400 system = factory.openAs("S1", "SECADM", "reset-secret");

        assertThat(system.getSystemName()).isEqualTo(HOST);
        assertThat(system.getUserId()).isEqualTo("SECADM");
    }

    @Test
    void openAsAcceptsCharArrayPassword() {
        IbmConnectionFactory factory = new IbmConnectionFactory(serversWith("S1", HOST, null, null));

        AS400 system = factory.openAs("S1", "USER1", "user-secret".toCharArray());

        assertThat(system.getSystemName()).isEqualTo(HOST);
        assertThat(system.getUserId()).isEqualTo("USER1");
    }

    @Test
    void openDisablesThePasswordCache() {
        IbmConnectionFactory factory = new IbmConnectionFactory(serversWith("S1", HOST, "APPUSER", "secret"));

        assertThat(factory.open("S1").isUsePasswordCache()).isFalse();
    }

    @Test
    void openAsDisablesThePasswordCache() {
        IbmConnectionFactory factory = new IbmConnectionFactory(serversWith("S1", HOST, "APPUSER", "secret"));

        assertThat(factory.openAs("S1", "USER1", "secret").isUsePasswordCache()).isFalse();
        assertThat(factory.openAs("S1", "USER1", "secret".toCharArray()).isUsePasswordCache()).isFalse();
    }

    @Test
    void nonSecureServerCreatesAPlainSystem() {
        IbmConnectionFactory factory = new IbmConnectionFactory(serversWith("S1", HOST, "APPUSER", "secret"));

        assertThat(factory.open("S1").isSecure()).isFalse();
    }

    @Test
    void secureServerCreatesASecureSystem() {
        ServerProperties servers = serversWith("S1", HOST, "APPUSER", "secret");
        servers.getServers().get("S1").setSecure(true);
        IbmConnectionFactory factory = new IbmConnectionFactory(servers);

        assertThat(factory.open("S1").isSecure()).isTrue();
        assertThat(factory.openAs("S1", "USER1", "secret").isSecure()).isTrue();
        assertThat(factory.openAs("S1", "USER1", "secret".toCharArray()).isSecure()).isTrue();
        assertThat(factory.open("S1").isUsePasswordCache()).isFalse();
    }
}
