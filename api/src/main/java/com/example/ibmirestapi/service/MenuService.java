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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

        List<Map<String, Object>> menus = accessGrantService.enabledMenus().stream()
                // ACTION rows are button permissions, not navigation entries.
                .filter(menu -> !"ACTION".equalsIgnoreCase(String.valueOf(menu.get("MENU_TYPE"))))
                .collect(Collectors.toList());
        if (menus.isEmpty()) {
            return capabilityMenus(server);
        }
        return buildTree(menus, accessGrantService.effectiveLevels(username), false);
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
        if (!accessGrantService.aclConfigured()) {
            // No ACL yet: every menu is open, so there is nothing to request.
            Map<String, Integer> levels = new LinkedHashMap<>();
            accessGrantService.enabledMenus()
                    .forEach(menu -> levels.put(String.valueOf(menu.get("MENU_KEY")), 2));
            return levels;
        }
        return accessGrantService.effectiveLevels(username);
    }

    public boolean aclConfigured() {
        return accessGrantService.aclConfigured();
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
