package com.example.ibmirestapi.security;

import com.example.ibmirestapi.config.AuthProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * Development/test resolver: reads {@code app.auth.user-groups}.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.auth", name = "mock", havingValue = "true", matchIfMissing = true)
public class MockGroupResolver implements GroupResolver {

    private final AuthProperties authProperties;

    @Override
    public List<String> groupsOf(String serverId, String user) {
        String normalized = user == null ? "" : user.trim().toUpperCase(Locale.ROOT);
        return authProperties.getUserGroups().entrySet().stream()
                .filter(entry -> entry.getKey() != null
                        && entry.getKey().equalsIgnoreCase(normalized))
                .findFirst()
                .map(entry -> entry.getValue() == null ? List.<String>of() : List.copyOf(entry.getValue()))
                .orElseGet(List::of);
    }
}
