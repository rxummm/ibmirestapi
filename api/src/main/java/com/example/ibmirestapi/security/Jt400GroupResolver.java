package com.example.ibmirestapi.security;

import com.example.ibmirestapi.config.AuthProperties;
import com.example.ibmirestapi.config.ServerProperties;
import com.example.ibmirestapi.ibmi.IbmConnectionFactory;
import com.example.ibmirestapi.ibmi.Jt400Call;
import com.ibm.as400.access.AS400;
import com.ibm.as400.access.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Real IBM i resolver using jt400. The primary group comes from the user
 * profile; supplemental groups are best effort. When the server is a mock,
 * has no host, or the system cannot be reached, the configured
 * {@code app.auth.user-groups} map is used instead so login keeps working.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.auth", name = "mock", havingValue = "false")
public class Jt400GroupResolver implements GroupResolver {

    private final ServerProperties serverProperties;
    private final AuthProperties authProperties;
    private final IbmConnectionFactory ibmConnectionFactory;

    @Override
    public List<String> groupsOf(String serverId, String user) {
        String normalized = user == null ? "" : user.trim().toUpperCase(Locale.ROOT);
        ServerProperties.ServerDef server = serverId == null
                ? null : serverProperties.getServers().get(serverId);
        if (server == null || server.isMock() || !StringUtils.hasText(server.getHost())) {
            log.debug("No IBM i connection for server {}; using configured groups for {}",
                    serverId, normalized);
            return configuredGroups(normalized);
        }

        AS400 system = connect(serverId);
        try {
            return Jt400Call.callChecked("user.groups", serverId, () -> {
                User profile = new User(system, normalized);
                List<String> groups = new ArrayList<>();
                addGroup(groups, profile.getGroupProfileName());
                try {
                    String[] supplemental = profile.getSupplementalGroups();
                    if (supplemental != null) {
                        for (String group : supplemental) {
                            addGroup(groups, group);
                        }
                    }
                } catch (Exception e) {
                    log.warn("Supplemental group lookup failed for user {} on {}: {}",
                            normalized, serverId, e.getMessage());
                }
                return groups;
            });
        } catch (Exception e) {
            log.warn("IBM i group lookup failed for user {} on {}; using configured groups: {}",
                    normalized, serverId, e.getMessage());
            return configuredGroups(normalized);
        } finally {
            system.disconnectAllServices();
        }
    }

    private AS400 connect(String serverId) {
        return ibmConnectionFactory.open(serverId);
    }

    private void addGroup(List<String> groups, String group) {
        if (!StringUtils.hasText(group)) {
            return;
        }
        String normalized = group.trim().toUpperCase(Locale.ROOT);
        if (!"*NONE".equals(normalized) && !groups.contains(normalized)) {
            groups.add(normalized);
        }
    }

    private List<String> configuredGroups(String user) {
        return authProperties.getUserGroups().entrySet().stream()
                .filter(entry -> entry.getKey() != null && entry.getKey().equalsIgnoreCase(user))
                .findFirst()
                .map(entry -> entry.getValue() == null ? List.<String>of() : List.copyOf(entry.getValue()))
                .orElseGet(List::of);
    }
}
