package com.example.ibmirestapi.control;

import com.example.ibmirestapi.config.ServerContext;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.security.GroupResolver;
import com.example.ibmirestapi.web.dto.BatchGrantRequest;
import com.example.ibmirestapi.web.dto.UpsertGrantRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Menu ACL evaluation and administration (modeled after iOpsDesk's
 * ACCESS_GRANT design).
 *
 * <p>Effective level per menu:
 * <ol>
 *   <li>base = max(EVERYONE grants, GROUP grants for all groups)</li>
 *   <li>a personal NONE wins over everything; otherwise max(base, personal)</li>
 *   <li>ancestors of visible menus get level 1</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccessGrantService {

    public static final String CAP_USE = "USE";
    public static final String CAP_VIEW = "VIEW";
    public static final String CAP_NONE = "NONE";

    private static final Set<String> CAPS = Set.of(CAP_USE, CAP_VIEW, CAP_NONE);
    private static final Set<String> SUBJECT_TYPES = Set.of("USER", "GROUP", "EVERYONE");

    private final JdbcTemplate controlJdbcTemplate;
    private final GroupResolver groupResolver;
    private final AccessEpochService accessEpochService;

    public List<Map<String, Object>> enabledMenus() {
        try {
            return controlJdbcTemplate.queryForList(
                    "SELECT MENU_KEY, PARENT_KEY, TITLE_KEY, PATH, ICON, SORT_NO, ZONE, MENU_TYPE,"
                            + " REQUIRES_WRITE_GROUP"
                            + " FROM MENU WHERE ENABLED = 'Y' ORDER BY SORT_NO, MENU_KEY");
        } catch (DataAccessException e) {
            return Collections.emptyList();
        }
    }

    public boolean aclConfigured() {
        try {
            Long count = controlJdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM ACCESS_GRANT WHERE STATUS = 'ACTIVE'"
                            + " AND (EXPIRY_AT IS NULL OR EXPIRY_AT > CURRENT_TIMESTAMP)", Long.class);
            return count != null && count > 0;
        } catch (DataAccessException e) {
            return false;
        }
    }

    public Map<String, Integer> effectiveLevels(String username) {
        String user = username == null ? "" : username.trim().toUpperCase();
        List<Map<String, Object>> menus = enabledMenus();
        Map<String, Integer> levels = new LinkedHashMap<>();
        menus.forEach(menu -> levels.put(String.valueOf(menu.get("MENU_KEY")), 0));
        if (menus.isEmpty()) {
            return levels;
        }

        List<Map<String, Object>> grants = activeGrants();
        List<String> groups = groupResolver.groupsOf(ServerContext.get(), user);

        for (String menuKey : new ArrayList<>(levels.keySet())) {
            int base = 0;
            base = Math.max(base, cap(grants, "EVERYONE", "*", menuKey));
            base = Math.max(base, cap(grants, "EVERYONE", menuKey, menuKey));
            for (String group : groups) {
                base = Math.max(base, cap(grants, "GROUP", group, menuKey));
            }

            int personalWildcard = cap(grants, "USER", user, "*");
            int personalExact = cap(grants, "USER", user, menuKey);

            int level;
            if (personalWildcard == 0 || personalExact == 0) {
                level = 0; // personal NONE overrides everything
            } else {
                level = Math.max(base, Math.max(personalWildcard, personalExact));
            }
            levels.put(menuKey, level);
        }

        inheritToAncestors(menus, levels);
        return levels;
    }

    private void inheritToAncestors(List<Map<String, Object>> menus, Map<String, Integer> levels) {
        Map<String, String> parents = new HashMap<>();
        menus.forEach(menu -> parents.put(
                String.valueOf(menu.get("MENU_KEY")),
                menu.get("PARENT_KEY") == null ? null : String.valueOf(menu.get("PARENT_KEY"))));

        for (String menuKey : new ArrayList<>(levels.keySet())) {
            if (levels.getOrDefault(menuKey, 0) < 1) {
                continue;
            }
            String parent = parents.get(menuKey);
            while (parent != null) {
                levels.put(parent, Math.max(levels.getOrDefault(parent, 0), 1));
                parent = parents.get(parent);
            }
        }
    }

    /**
     * @return 2 for USE, 1 for VIEW, 0 for NONE, -1 when no grant exists.
     */
    private int cap(List<Map<String, Object>> grants, String subjectType, String subjectId, String menuKey) {
        int result = -1;
        for (Map<String, Object> grant : grants) {
            if (!subjectType.equalsIgnoreCase(String.valueOf(grant.get("SUBJECT_TYPE")))
                    || !subjectId.equalsIgnoreCase(String.valueOf(grant.get("SUBJECT_ID")))
                    || !menuKey.equalsIgnoreCase(String.valueOf(grant.get("MENU_KEY")))) {
                continue;
            }
            String cap = String.valueOf(grant.get("CAP"));
            int value = CAP_USE.equals(cap) ? 2 : CAP_VIEW.equals(cap) ? 1 : 0;
            result = Math.max(result, value);
        }
        return result;
    }

    private List<Map<String, Object>> activeGrants() {
        try {
            return controlJdbcTemplate.queryForList(
                    "SELECT SUBJECT_TYPE, SUBJECT_ID, MENU_KEY, CAP FROM ACCESS_GRANT"
                            + " WHERE STATUS = 'ACTIVE'"
                            + " AND (EXPIRY_AT IS NULL OR EXPIRY_AT > CURRENT_TIMESTAMP)");
        } catch (DataAccessException e) {
            return Collections.emptyList();
        }
    }

    /* ------------------------------------------------------------------ */
    /* Administration                                                      */
    /* ------------------------------------------------------------------ */

    public List<Map<String, Object>> listGrants() {
        return controlJdbcTemplate.queryForList(
                "SELECT ID, SUBJECT_TYPE, SUBJECT_ID, MENU_KEY, CAP, SOURCE, STATUS, REASON,"
                        + " EXPIRY_AT, CREATED_AT, UPDATED_AT FROM ACCESS_GRANT"
                        + " ORDER BY SUBJECT_TYPE, SUBJECT_ID, MENU_KEY");
    }

    @Transactional("controlTransactionManager")
    public Map<String, Object> upsert(UpsertGrantRequest request, String admin) {
        String subjectType = normalize(request.getSubjectType(), "subjectType");
        String subjectId = normalize(request.getSubjectId(), "subjectId");
        String menuKey = normalize(request.getMenuKey(), "menuKey");
        String cap = normalize(request.getCap(), "cap");

        if (!SUBJECT_TYPES.contains(subjectType)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "subjectType must be USER, GROUP or EVERYONE");
        }
        if (!CAPS.contains(cap)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "cap must be USE, VIEW or NONE");
        }
        if ("GROUP".equals(subjectType) && "*".equals(subjectId)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Wildcard is not allowed for GROUP");
        }
        if (!"*".equals(menuKey) && enabledMenus().stream()
                .noneMatch(menu -> menuKey.equalsIgnoreCase(String.valueOf(menu.get("MENU_KEY"))))) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Unknown menu: " + menuKey);
        }

        Timestamp now = Timestamp.from(Instant.now());
        Timestamp expiry = request.getExpiryAt() == null ? null : Timestamp.from(request.getExpiryAt());

        List<Map<String, Object>> existing = controlJdbcTemplate.queryForList(
                "SELECT ID FROM ACCESS_GRANT WHERE SUBJECT_TYPE = ? AND SUBJECT_ID = ? AND MENU_KEY = ?",
                subjectType, subjectId, menuKey);

        String id;
        if (existing.isEmpty()) {
            id = UUID.randomUUID().toString();
            controlJdbcTemplate.update(
                    "INSERT INTO ACCESS_GRANT (ID, SUBJECT_TYPE, SUBJECT_ID, MENU_KEY, CAP, SOURCE,"
                            + " STATUS, REASON, EXPIRY_AT, CREATED_AT, UPDATED_AT)"
                            + " VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                    id, subjectType, subjectId, menuKey, cap, "ADMIN",
                    "ACTIVE", request.getReason(), expiry, now, now);
        } else {
            id = String.valueOf(existing.get(0).get("ID"));
            controlJdbcTemplate.update(
                    "UPDATE ACCESS_GRANT SET CAP = ?, SOURCE = 'ADMIN', STATUS = 'ACTIVE',"
                            + " REASON = ?, EXPIRY_AT = ?, UPDATED_AT = ? WHERE ID = ?",
                    cap, request.getReason(), expiry, now, id);
        }

        log.info("audit access-grant admin={} subject={}:{} menu={} cap={}",
                admin, subjectType, subjectId, menuKey, cap);
        accessEpochService.bump();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("subjectType", subjectType);
        result.put("subjectId", subjectId);
        result.put("menuKey", menuKey);
        result.put("cap", cap);
        return result;
    }

    @Transactional("controlTransactionManager")
    public void revoke(String id, String admin) {
        int updated = controlJdbcTemplate.update(
                "UPDATE ACCESS_GRANT SET STATUS = 'REVOKED', UPDATED_AT = ? WHERE ID = ?",
                Timestamp.from(Instant.now()), id);
        if (updated == 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Grant not found: " + id);
        }
        accessEpochService.bump();
        log.info("audit access-grant-revoke admin={} grant={}", admin, id);
    }

    /**
     * Grants USE for an approved access request (SOURCE=SELF).
     */
    @Transactional("controlTransactionManager")
    public String grantUseForRequest(String username, String menuKey, String reason) {
        Timestamp now = Timestamp.from(Instant.now());
        List<Map<String, Object>> existing = controlJdbcTemplate.queryForList(
                "SELECT ID FROM ACCESS_GRANT WHERE SUBJECT_TYPE = 'USER' AND SUBJECT_ID = ? AND MENU_KEY = ?",
                username, menuKey);

        String id;
        if (existing.isEmpty()) {
            id = UUID.randomUUID().toString();
            controlJdbcTemplate.update(
                    "INSERT INTO ACCESS_GRANT (ID, SUBJECT_TYPE, SUBJECT_ID, MENU_KEY, CAP, SOURCE,"
                            + " STATUS, REASON, CREATED_AT, UPDATED_AT) VALUES (?,?,?,?,?,?,?,?,?,?)",
                    id, "USER", username, menuKey, CAP_USE, "SELF", "ACTIVE", reason, now, now);
        } else {
            id = String.valueOf(existing.get(0).get("ID"));
            controlJdbcTemplate.update(
                    "UPDATE ACCESS_GRANT SET CAP = ?, SOURCE = 'SELF', STATUS = 'ACTIVE',"
                            + " REASON = ?, UPDATED_AT = ? WHERE ID = ?",
                    CAP_USE, reason, now, id);
        }
        accessEpochService.bump();
        return id;
    }

    /**
     * Applies the same grant to every subject/menu combination.
     * Note: the control datasource has no transaction manager, so a failure
     * mid-way leaves earlier rows applied (they are individually valid).
     */
    @Transactional("controlTransactionManager")
    public int batchUpsert(BatchGrantRequest request, String admin) {
        if (request.getSubjectIds() == null || request.getSubjectIds().isEmpty()
                || request.getMenuKeys() == null || request.getMenuKeys().isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "subjectIds and menuKeys are required");
        }
        int count = 0;
        for (String subjectId : request.getSubjectIds()) {
            for (String menuKey : request.getMenuKeys()) {
                UpsertGrantRequest single = new UpsertGrantRequest();
                single.setSubjectType(request.getSubjectType());
                single.setSubjectId(subjectId);
                single.setMenuKey(menuKey);
                single.setCap(request.getCap());
                single.setReason(request.getReason());
                single.setExpiryAt(request.getExpiryAt());
                upsert(single, admin);
                count++;
            }
        }
        return count;
    }

    /**
     * Revokes a personal grant after an approved revoke request.
     */
    @Transactional("controlTransactionManager")
    public String revokePersonalGrant(String username, String menuKey, String reason) {
        List<Map<String, Object>> existing = controlJdbcTemplate.queryForList(
                "SELECT ID FROM ACCESS_GRANT WHERE SUBJECT_TYPE = 'USER' AND SUBJECT_ID = ?"
                        + " AND MENU_KEY = ? AND STATUS = 'ACTIVE' AND CAP <> 'NONE'",
                username, menuKey);
        if (existing.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "No personal grant to revoke");
        }
        String id = String.valueOf(existing.get(0).get("ID"));
        controlJdbcTemplate.update(
                "UPDATE ACCESS_GRANT SET STATUS = 'REVOKED', REASON = ?, UPDATED_AT = ? WHERE ID = ?",
                reason, Timestamp.from(Instant.now()), id);
        accessEpochService.bump();
        return id;
    }

    private String normalize(String value, String field) {
        if (!StringUtils.hasText(value)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, field + " is required");
        }
        return value.trim().toUpperCase();
    }
}
