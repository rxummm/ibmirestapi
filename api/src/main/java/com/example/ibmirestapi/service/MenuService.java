package com.example.ibmirestapi.service;

import com.example.ibmirestapi.config.ServerProperties;
import com.example.ibmirestapi.control.AccessGrantService;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.web.dto.MenuNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Builds the menu tree for a user.
 *
 * <p>When no ACL grants exist yet, the menu falls back to server capabilities
 * (everything usable), so existing behavior is preserved until an
 * administrator configures the ACL.
 */
@Service
@RequiredArgsConstructor
public class MenuService {

    public static final String ZONE_PUBLIC = "PUBLIC";
    public static final String ZONE_WORK = "WORK";

    private final ServerProperties serverProperties;
    private final AccessGrantService accessGrantService;

    public List<MenuNode> menusFor(String serverId, String username) {
        ServerProperties.ServerDef server = serverProperties.getServers().get(serverId);
        if (server == null) {
            throw new ApiException(ErrorCode.SERVER_NOT_FOUND, "Unknown server: " + serverId);
        }
        if (!accessGrantService.aclConfigured()) {
            return capabilityMenus(server);
        }

        List<Map<String, Object>> allMenus = accessGrantService.enabledMenus();
        List<Map<String, Object>> menus = allMenus.stream()
                // ACTION rows are button permissions, not navigation entries.
                .filter(menu -> !"ACTION".equalsIgnoreCase(String.valueOf(menu.get("MENU_TYPE"))))
                // Users only navigate the PUBLIC and WORK zones.
                .filter(this::visibleToUser)
                .collect(Collectors.toList());
        if (menus.isEmpty()) {
            return capabilityMenus(server);
        }
        Map<String, Integer> levels = withPublicZone(allMenus,
                accessGrantService.effectiveLevelsFor(serverId, username));
        return buildTree(menus, levels, false);
    }

    /**
     * Full menu tree (including level 0) for the administration console.
     */
    public List<MenuNode> adminTree(String username) {
        Map<String, Integer> levels;
        if (!accessGrantService.aclConfigured()) {
            // No ACL yet: every menu is usable, same as the runtime fallback.
            levels = new LinkedHashMap<>();
            accessGrantService.enabledMenus()
                    .forEach(menu -> levels.put(String.valueOf(menu.get("MENU_KEY")), 2));
        } else {
            levels = accessGrantService.effectiveLevels(username);
        }
        return buildTree(accessGrantService.enabledMenus(), levels, true);
    }

    /**
     * Effective level per menu key as the user actually experiences it:
     * everything usable while the ACL is not configured, otherwise the
     * ACL result.
     */
    public Map<String, Integer> levelsFor(String serverId, String username) {
        ServerProperties.ServerDef server = serverProperties.getServers().get(serverId);
        if (server == null) {
            throw new ApiException(ErrorCode.SERVER_NOT_FOUND, "Unknown server: " + serverId);
        }
        List<Map<String, Object>> menus = accessGrantService.enabledMenus();
        if (!accessGrantService.aclConfigured()) {
            // No ACL yet: every menu is open, so there is nothing to request.
            Map<String, Integer> levels = new LinkedHashMap<>();
            menus.forEach(menu -> levels.put(String.valueOf(menu.get("MENU_KEY")), 2));
            return levels;
        }
        return withPublicZone(menus, accessGrantService.effectiveLevelsFor(serverId, username));
    }

    public boolean aclConfigured() {
        return accessGrantService.aclConfigured();
    }

    /**
     * Menu keys that require membership of a write group. Populated from the
     * MENU.REQUIRES_WRITE_GROUP metadata instead of a hardcoded list.
     */
    public Set<String> writeRequiredMenus() {
        return accessGrantService.enabledMenus().stream()
                .filter(menu -> "Y".equalsIgnoreCase(String.valueOf(menu.get("REQUIRES_WRITE_GROUP"))))
                .map(menu -> String.valueOf(menu.get("MENU_KEY")).toUpperCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }

    /**
     * PUBLIC menus are usable by everyone, regardless of grants, and keep
     * their ancestors visible so the tree stays connected.
     */
    private Map<String, Integer> withPublicZone(List<Map<String, Object>> menus,
                                               Map<String, Integer> levels) {
        Map<String, Map<String, Object>> byKey = new LinkedHashMap<>();
        menus.forEach(row -> byKey.put(String.valueOf(row.get("MENU_KEY")).toUpperCase(), row));

        Map<String, Integer> result = new LinkedHashMap<>(levels);
        for (Map<String, Object> row : menus) {
            if (!isPublic(row)) {
                continue;
            }
            result.put(String.valueOf(row.get("MENU_KEY")), 2);

            String parent = parentKey(row);
            Set<String> seen = new HashSet<>();
            while (parent != null && seen.add(parent.toUpperCase())) {
                Map<String, Object> parentRow = byKey.get(parent.toUpperCase());
                if (parentRow == null) {
                    break;
                }
                result.merge(String.valueOf(parentRow.get("MENU_KEY")), 1, Math::max);
                parent = parentKey(parentRow);
            }
        }
        return result;
    }

    private boolean visibleToUser(Map<String, Object> menu) {
        String zone = zone(menu);
        return ZONE_PUBLIC.equals(zone) || ZONE_WORK.equals(zone);
    }

    private boolean isPublic(Map<String, Object> menu) {
        return ZONE_PUBLIC.equals(zone(menu));
    }

    private String zone(Map<String, Object> menu) {
        Object value = menu.get("ZONE");
        return value == null || String.valueOf(value).trim().isEmpty()
                ? ZONE_WORK
                : String.valueOf(value).trim().toUpperCase();
    }

    private String parentKey(Map<String, Object> menu) {
        Object value = menu.get("PARENT_KEY");
        return value == null || String.valueOf(value).trim().isEmpty()
                ? null
                : String.valueOf(value);
    }

    private List<MenuNode> buildTree(List<Map<String, Object>> rows,
                                    Map<String, Integer> levels,
                                    boolean includeHidden) {
        Map<String, MenuNode> nodes = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String key = String.valueOf(row.get("MENU_KEY"));
            int level = levels.getOrDefault(key, 0);
            if (!includeHidden && level <= 0) {
                continue;
            }
            nodes.put(key, new MenuNode(
                    key,
                    String.valueOf(row.get("TITLE_KEY")),
                    row.get("PATH") == null ? null : String.valueOf(row.get("PATH")),
                    row.get("ICON") == null ? null : String.valueOf(row.get("ICON")),
                    level,
                    row.get("ZONE") == null ? null : String.valueOf(row.get("ZONE")),
                    row.get("SORT_NO") instanceof Number ? ((Number) row.get("SORT_NO")).intValue() : null,
                    row.get("PARENT_KEY") == null ? null : String.valueOf(row.get("PARENT_KEY")),
                    new ArrayList<>()));
        }

        List<MenuNode> roots = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            MenuNode node = nodes.get(String.valueOf(row.get("MENU_KEY")));
            if (node == null) {
                continue;
            }
            String parentKey = row.get("PARENT_KEY") == null ? null : String.valueOf(row.get("PARENT_KEY"));
            MenuNode parent = parentKey == null ? null : nodes.get(parentKey);
            if (parent != null) {
                parent.getChildren().add(node);
            } else {
                roots.add(node);
            }
        }
        return roots;
    }

    private List<MenuNode> capabilityMenus(ServerProperties.ServerDef server) {
        List<MenuNode> menus = new ArrayList<>();
        menus.add(node("core.home", "menu.home", "/", "Home"));
        menus.add(node("core.data", "menu.data", "/data", "Folder"));
        menus.add(node("core.query", "menu.query", "/query", "Search"));

        if (server.getCapabilities().contains("orders")) {
            menus.add(node("orders.list", "menu.orders", "/orders", "Tickets"));
        }
        if (server.getCapabilities().contains("customers")) {
            menus.add(node("customers.list", "menu.customers", "/customers", "User"));
        }
        if (server.getCapabilities().contains("calendar")) {
            menus.add(node("calendar.manage", "menu.calendar", "/calendar", "Calendar"));
        }
        return menus;
    }

    private MenuNode node(String menuKey, String titleKey, String path, String icon) {
        return new MenuNode(menuKey, titleKey, path, icon, 2, "WORK", null, null, Collections.emptyList());
    }
}
