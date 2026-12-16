package com.example.ibmirestapi.security;

import com.example.ibmirestapi.config.AuthProperties;
import com.example.ibmirestapi.config.ServerProperties;
import com.example.ibmirestapi.ibmi.IbmConnectionFactory;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GroupResolverTest {

    @Test
    void mockResolverReadsConfiguredGroupsCaseInsensitively() {
        AuthProperties auth = new AuthProperties();
        auth.getUserGroups().put("USER1", List.of("GRPUSER", "GRPDATA"));

        GroupResolver resolver = new MockGroupResolver(auth);

        assertThat(resolver.groupsOf("US400CND", "user1")).containsExactly("GRPUSER", "GRPDATA");
    }

    @Test
    void mockResolverReturnsEmptyListForUserWithoutGroups() {
        AuthProperties auth = new AuthProperties();
        auth.getUserGroups().put("USER1", List.of("GRPUSER"));

        GroupResolver resolver = new MockGroupResolver(auth);

        assertThat(resolver.groupsOf("US400CND", "NOBODY")).isEmpty();
    }

    @Test
    void jt400ResolverFallsBackToConfiguredGroupsForMockServer() {
        AuthProperties auth = new AuthProperties();
        auth.getUserGroups().put("USER1", List.of("GRPUSER"));

        ServerProperties servers = new ServerProperties();
        ServerProperties.ServerDef server = new ServerProperties.ServerDef();
        server.setMock(true);
        servers.getServers().put("MOCK1", server);

        GroupResolver resolver = new Jt400GroupResolver(servers, auth, new IbmConnectionFactory(servers));

        assertThat(resolver.groupsOf("MOCK1", "USER1")).containsExactly("GRPUSER");
    }

    @Test
    void jt400ResolverFallsBackWhenNoIbmIConnectionIsConfigured() {
        AuthProperties auth = new AuthProperties();
        auth.getUserGroups().put("USER1", List.of("GRPUSER"));

        ServerProperties servers = new ServerProperties();
        ServerProperties.ServerDef server = new ServerProperties.ServerDef();
        server.setMock(false);
        server.setHost(null);
        servers.getServers().put("REMOTE1", server);

        GroupResolver resolver = new Jt400GroupResolver(servers, auth, new IbmConnectionFactory(servers));

        assertThat(resolver.groupsOf("REMOTE1", "USER1")).containsExactly("GRPUSER");
        assertThat(resolver.groupsOf("REMOTE1", "NOBODY")).isEmpty();
    }

    @Test
    void jt400ResolverFallsBackWhenServerIsUnknown() {
        AuthProperties auth = new AuthProperties();
        ServerProperties servers = new ServerProperties();

        GroupResolver resolver = new Jt400GroupResolver(servers, auth, new IbmConnectionFactory(servers));

        assertThat(resolver.groupsOf("UNKNOWN", "USER1")).isEmpty();
    }
}
