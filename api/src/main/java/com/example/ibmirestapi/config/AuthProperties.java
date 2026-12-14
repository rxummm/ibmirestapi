package com.example.ibmirestapi.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Data
@Component
@ConfigurationProperties(prefix = "app.auth")
public class AuthProperties {

    /**
     * When true, IBM i password checks are simulated (development and tests).
     */
    private boolean mock = true;

    /**
     * Passwords used by the mock authenticator, keyed by IBM i user profile.
     */
    private Map<String, String> mockUsers = new LinkedHashMap<>();

    /**
     * IBM i group profiles allowed to write (e.g. delete orders). Everything
     * else is read-only even on servers with the orders capability.
     */
    private List<String> writeGroups = new ArrayList<>();

    /**
     * IBM i group profiles per user, used by the menu ACL. In a real
     * environment this is eventually resolved from IBM i group membership.
     */
    private Map<String, List<String>> userGroups = new LinkedHashMap<>();
}
