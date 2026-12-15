package com.example.ibmirestapi.control;

import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.web.dto.MenuRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Administration of the MENU table (create / partial update / delete).
 *
 * <p>Menu keys are treated case-insensitively for lookup and uniqueness even
 * though the primary key is case-sensitive: grants are stored uppercase while
 * the seeded menus are lowercase.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MenuAdminService {

    private static final String COLUMNS =
            "MENU_KEY, PARENT_KEY, TITLE_KEY, PATH, ICON, SORT_NO, ZONE, ENABLED";

    private final JdbcTemplate controlJdbcTemplate;
    private final AccessEpochService accessEpochService;

    @Transactional("controlTransactionManager")
    public Map<String, Object> create(MenuRequest request, String admin) {
        if (request == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Request body is required");
        }
        String menuKey = required(request.getMenuKey(), "menuKey");
        checkLength(menuKey, 60, "menuKey");
        String titleKey = required(request.getTitleKey(), "titleKey");
        checkLength(titleKey, 120, "titleKey");

        if (exists(menuKey)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "菜单已存在: " + menuKey);
        }

        String parentKey = trimToNull(request.getParentKey());
        if (parentKey != null) {
            checkLength(parentKey, 60, "parentKey");
            requireExists(parentKey);
            if (parentKey.equalsIgnoreCase(menuKey)) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, "parentKey 不能是自身");
            }
        }

        String zone = normalizeZone(request.getZone());
        if (parentKey != null) {
            requireParentZone(parentKey, zone);
        }
        String enabled = normalizeEnabled(request.getEnabled(), "Y");
        Integer sortNo = request.getSortNo() == null ? 0 : request.getSortNo();
        String path = trimToNull(request.getPath());
        String icon = trimToNull(request.getIcon());
        checkLength(path, 120, "path");
        checkLength(icon, 40, "icon");

        controlJdbcTemplate.update(
                "INSERT INTO MENU (" + COLUMNS + ") VALUES (?,?,?,?,?,?,?,?)",
                menuKey, parentKey, titleKey, path, icon, sortNo, zone, enabled);

        log.info("audit menu-create admin={} menu={} parent={}", admin, menuKey, parentKey);
        accessEpochService.bump();
        return toMenu(find(menuKey));
    }

    /**
     * Partial update. Only keys present in {@code patch} are changed; an
     * explicit {@code null} (or blank) parentKey/path/icon clears the column.
     */
    @Transactional("controlTransactionManager")
    public Map<String, Object> update(String menuKey, Map<String, Object> patch, String admin) {
        Map<String, Object> existing = find(menuKey);
        String key = String.valueOf(existing.get("MENU_KEY"));
        if (patch == null) {
            patch = Map.of();
        }

        String currentZone = zoneOf(existing);
        String newZone = currentZone;
        List<String> sets = new ArrayList<>();
        List<Object> args = new ArrayList<>();

        if (patch.containsKey("parentKey")) {
            String parentKey = trimToNull(patch.get("parentKey"));
            if (parentKey == null) {
                sets.add("PARENT_KEY = NULL");
            } else {
                checkLength(parentKey, 60, "parentKey");
                requireExists(parentKey);
                if (parentKey.equalsIgnoreCase(key)) {
                    throw new ApiException(ErrorCode.INVALID_REQUEST, "parentKey 不能是自身");
                }
                ensureNoCycle(key, parentKey);
                sets.add("PARENT_KEY = ?");
                args.add(parentKey);
            }
        }
        if (patch.containsKey("titleKey")) {
            String titleKey = required(text(patch.get("titleKey")), "titleKey");
            checkLength(titleKey, 120, "titleKey");
            sets.add("TITLE_KEY = ?");
            args.add(titleKey);
        }
        if (patch.containsKey("path")) {
            String path = trimToNull(patch.get("path"));
            checkLength(path, 120, "path");
            sets.add("PATH = ?");
            args.add(path);
        }
        if (patch.containsKey("icon")) {
            String icon = trimToNull(patch.get("icon"));
            checkLength(icon, 40, "icon");
            sets.add("ICON = ?");
            args.add(icon);
        }
        if (patch.containsKey("sortNo")) {
            sets.add("SORT_NO = ?");
            args.add(sortNo(patch.get("sortNo")));
        }
        if (patch.containsKey("zone")) {
            if (!StringUtils.hasText(text(patch.get("zone")))) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, "zone 不能为空");
            }
            newZone = normalizeZone(text(patch.get("zone")));
            sets.add("ZONE = ?");
            args.add(newZone);
        }
        if (patch.containsKey("enabled")) {
            sets.add("ENABLED = ?");
            args.add(normalizeEnabled(text(patch.get("enabled")), null));
        }

        String effectiveParent = patch.containsKey("parentKey")
                ? trimToNull(patch.get("parentKey"))
                : trimToNull(existing.get("PARENT_KEY"));
        if (effectiveParent != null) {
            requireParentZone(effectiveParent, newZone);
        }
        if (!newZone.equals(currentZone)) {
            requireChildrenZone(key, newZone);
        }

        if (!sets.isEmpty()) {
            args.add(key);
            controlJdbcTemplate.update(
                    "UPDATE MENU SET " + String.join(", ", sets) + " WHERE MENU_KEY = ?",
                    args.toArray());
            log.info("audit menu-update admin={} menu={} fields={}", admin, key, sets.size());
            accessEpochService.bump();
        }
        return toMenu(find(key));
    }

    @Transactional("controlTransactionManager")
    public void delete(String menuKey, String admin) {
        Map<String, Object> existing = find(menuKey);
        String key = String.valueOf(existing.get("MENU_KEY"));

        Long children = controlJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM MENU WHERE UPPER(PARENT_KEY) = UPPER(?)", Long.class, key);
        if (children != null && children > 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "菜单存在子菜单，不能删除: " + key);
        }
        Long grants = controlJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ACCESS_GRANT WHERE UPPER(MENU_KEY) = UPPER(?)", Long.class, key);
        if (grants != null && grants > 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "菜单已被授权引用，不能删除: " + key);
        }

        controlJdbcTemplate.update("DELETE FROM MENU WHERE MENU_KEY = ?", key);
        accessEpochService.bump();
        log.info("audit menu-delete admin={} menu={}", admin, key);
    }

    private Map<String, Object> find(String menuKey) {
        List<Map<String, Object>> rows = controlJdbcTemplate.queryForList(
                "SELECT " + COLUMNS + " FROM MENU WHERE UPPER(MENU_KEY) = UPPER(?)",
                required(menuKey, "menuKey"));
        if (rows.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "菜单不存在: " + menuKey);
        }
        return rows.get(0);
    }

    private boolean exists(String menuKey) {
        Long count = controlJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM MENU WHERE UPPER(MENU_KEY) = UPPER(?)", Long.class, menuKey);
        return count != null && count > 0;
    }

    private void requireExists(String parentKey) {
        if (!exists(parentKey)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "父菜单不存在: " + parentKey);
        }
    }

    private void ensureNoCycle(String menuKey, String newParent) {
        Map<String, String> parents = new HashMap<>();
        controlJdbcTemplate.queryForList("SELECT MENU_KEY, PARENT_KEY FROM MENU").forEach(row -> {
            String key = String.valueOf(row.get("MENU_KEY")).toUpperCase();
            Object parent = row.get("PARENT_KEY");
            parents.put(key, parent == null ? null : String.valueOf(parent).toUpperCase());
        });

        Set<String> seen = new HashSet<>();
        String cursor = newParent.toUpperCase();
        while (cursor != null && seen.add(cursor)) {
            if (cursor.equalsIgnoreCase(menuKey)) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, "parentKey 会形成循环引用");
            }
            cursor = parents.get(cursor);
        }
    }

    private Map<String, Object> toMenu(Map<String, Object> row) {
        Map<String, Object> menu = new LinkedHashMap<>();
        menu.put("menuKey", row.get("MENU_KEY"));
        menu.put("parentKey", row.get("PARENT_KEY"));
        menu.put("titleKey", row.get("TITLE_KEY"));
        menu.put("path", row.get("PATH"));
        menu.put("icon", row.get("ICON"));
        menu.put("sortNo", row.get("SORT_NO"));
        menu.put("zone", row.get("ZONE"));
        menu.put("enabled", row.get("ENABLED"));
        return menu;
    }

    private String normalizeZone(String zone) {
        String value = StringUtils.hasText(zone) ? zone.trim().toUpperCase() : "WORK";
        checkLength(value, 16, "zone");
        if (!"WORK".equals(value) && !"PUBLIC".equals(value)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "zone 只能是 PUBLIC 或 WORK");
        }
        return value;
    }

    private String zoneOf(Map<String, Object> row) {
        Object value = row.get("ZONE");
        return value == null || !StringUtils.hasText(String.valueOf(value))
                ? "WORK"
                : String.valueOf(value).trim().toUpperCase();
    }

    /**
     * A child must stay in the same ZONE as its parent: PUBLIC menus are open
     * to everyone, WORK menus go through the access-request flow.
     */
    private void requireParentZone(String parentKey, String zone) {
        String parentZone = zoneOf(find(parentKey));
        if (!parentZone.equals(zone)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST,
                    "子菜单 ZONE(" + zone + ") 必须与父菜单 " + parentKey + " 的 ZONE(" + parentZone + ") 一致");
        }
    }

    private void requireChildrenZone(String menuKey, String zone) {
        List<Map<String, Object>> children = controlJdbcTemplate.queryForList(
                "SELECT MENU_KEY, ZONE FROM MENU WHERE UPPER(PARENT_KEY) = UPPER(?)", menuKey);
        for (Map<String, Object> child : children) {
            String childZone = zoneOf(child);
            if (!childZone.equals(zone)) {
                throw new ApiException(ErrorCode.INVALID_REQUEST,
                        "菜单 " + menuKey + " 的 ZONE(" + zone + ") 与子菜单 "
                                + child.get("MENU_KEY") + " 的 ZONE(" + childZone + ") 不一致");
            }
        }
    }

    private String normalizeEnabled(String enabled, String defaultValue) {
        if (!StringUtils.hasText(enabled)) {
            if (defaultValue == null) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, "enabled 不能为空");
            }
            return defaultValue;
        }
        String value = enabled.trim().toUpperCase();
        if (!"Y".equals(value) && !"N".equals(value)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "enabled 只能是 Y 或 N");
        }
        return value;
    }

    private Integer sortNo(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "sortNo 必须是整数");
        }
    }

    private String required(String value, String field) {
        if (!StringUtils.hasText(value)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, field + " 不能为空");
        }
        return value.trim();
    }

    private String trimToNull(Object value) {
        String text = text(value);
        return StringUtils.hasText(text) ? text.trim() : null;
    }

    private String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private void checkLength(String value, int max, String field) {
        if (value != null && value.length() > max) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, field + " 长度不能超过 " + max);
        }
    }
}
