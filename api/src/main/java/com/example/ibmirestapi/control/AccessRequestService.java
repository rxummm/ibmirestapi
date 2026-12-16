package com.example.ibmirestapi.control;

import com.example.ibmirestapi.config.AccessProperties;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.service.MenuService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Menu access requests: users ask for a menu they cannot use yet, an
 * administrator approves or rejects. Approval writes an ACCESS_GRANT
 * (SOURCE=SELF, CAP=USE).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccessRequestService {

    private final JdbcTemplate controlJdbcTemplate;
    private final ControlDao controlDao;
    private final AccessGrantService accessGrantService;
    private final MenuService menuService;
    private final ApproverService approverService;
    private final NotificationService notificationService;
    private final AccessProperties accessProperties;

    public List<Map<String, Object>> catalog(String username, String serverId) {
        Map<String, Integer> levels = menuService.levelsFor(serverId, username);
        Set<String> banned = personallyBanned(username, serverId);

        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> menu : accessGrantService.enabledMenus()) {
            String menuKey = String.valueOf(menu.get("MENU_KEY"));
            int level = levels.getOrDefault(menuKey, 0);
            if (level >= 2 || banned.contains(menuKey)) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("menuKey", menuKey);
            item.put("titleKey", menu.get("TITLE_KEY"));
            item.put("path", menu.get("PATH"));
            item.put("level", level);
            result.add(item);
        }
        return result;
    }

    public Map<String, Object> submit(String username, String serverId, String menuKey, String reason, String requestType) {
        if (!StringUtils.hasText(menuKey) || !StringUtils.hasText(reason)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "menuKey and reason are required");
        }
        String user = username.toUpperCase();
        String menu = menuKey.trim().toUpperCase();

        boolean known = accessGrantService.enabledMenus().stream()
                .anyMatch(row -> menu.equalsIgnoreCase(String.valueOf(row.get("MENU_KEY"))));
        if (!known) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Unknown menu: " + menu);
        }
        String type = requestType == null ? "GRANT" : requestType.trim().toUpperCase();
        if (!type.equals("GRANT") && !type.equals("REVOKE")) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "requestType must be GRANT or REVOKE");
        }
        int level = accessGrantService.effectiveLevelsFor(serverId, user).getOrDefault(menu, 0);
        if (type.equals("GRANT")) {
            if (personallyBanned(user, serverId).contains(menu)) {
                throw new ApiException(ErrorCode.RESET_NOT_ALLOWED, "该菜单已被禁止，无法申请");
            }
            if (level >= 2) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, "该菜单已经可用");
            }
        } else if (!hasPersonalGrant(user, menu, serverId)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "当前没有个人授权可取消");
        }

        Long pending = controlJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ACCESS_REQUEST WHERE USERNAME = ? AND SERVER_ID = ?"
                        + " AND MENU_KEY = ? AND STATUS = 'PENDING'",
                Long.class, user, serverId, menu);
        if (pending != null && pending > 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "已有待审批的申请");
        }
        requireCooldownElapsed(user, menu);

        String id = UUID.randomUUID().toString();
        controlJdbcTemplate.update(
                "INSERT INTO ACCESS_REQUEST (ID, USERNAME, SERVER_ID, MENU_KEY, REASON, REQUEST_TYPE, STATUS, CREATED_AT)"
                        + " VALUES (?,?,?,?,?,?,?,?)",
                id, user, serverId, menu, reason.trim(), type, "PENDING", Timestamp.from(Instant.now()));

        log.info("audit access-request user={} server={} menu={} type={}", user, serverId, menu, type);
        return controlJdbcTemplate.queryForMap("SELECT * FROM ACCESS_REQUEST WHERE ID = ?", id);
    }

    public List<Map<String, Object>> mine(String username) {
        return controlJdbcTemplate.queryForList(
                "SELECT * FROM ACCESS_REQUEST WHERE USERNAME = ? ORDER BY CREATED_AT DESC",
                username.toUpperCase());
    }

    /**
     * Menus with a personal grant, i.e. the only ones a user may ask to revoke.
     */
    public List<Map<String, Object>> granted(String username) {
        String user = username.toUpperCase();
        Set<String> personal = new HashSet<>();
        for (Map<String, Object> grant : controlDao.personalActiveGrants(user)) {
            personal.add(String.valueOf(grant.get("MENU_KEY")).toUpperCase());
        }
        if (personal.isEmpty()) {
            return Collections.emptyList();
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> menu : accessGrantService.enabledMenus()) {
            String menuKey = String.valueOf(menu.get("MENU_KEY"));
            // Grants are stored uppercase; MENU keys are seeded lowercase.
            if (!personal.contains(menuKey.toUpperCase())) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("menuKey", menuKey);
            item.put("titleKey", menu.get("TITLE_KEY"));
            item.put("path", menu.get("PATH"));
            result.add(item);
        }
        return result;
    }

    public void cancel(String id, String username) {
        int updated = controlJdbcTemplate.update(
                "UPDATE ACCESS_REQUEST SET STATUS = 'CANCELLED', DECIDED_AT = ?"
                        + " WHERE ID = ? AND USERNAME = ? AND STATUS = 'PENDING'",
                Timestamp.from(Instant.now()), id, username.toUpperCase());
        if (updated == 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Request not pending or not yours: " + id);
        }
        log.info("audit access-request-cancel user={} request={}", username, id);
    }

    public List<Map<String, Object>> inbox() {
        return controlJdbcTemplate.queryForList(
                "SELECT * FROM ACCESS_REQUEST WHERE STATUS = 'PENDING' ORDER BY CREATED_AT");
    }

    /**
     * Inbox annotated with the scope the given administrator would decide
     * under: PRIMARY (GROUP match), FALLBACK (ZONE/ALL match) or null.
     */
    public List<Map<String, Object>> inbox(String admin) {
        List<Map<String, Object>> rows = inbox();
        if (admin == null) {
            return rows;
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>(row);
            item.put("approverScope",
                    approverService.scopeFor(String.valueOf(row.get("MENU_KEY")), admin));
            result.add(item);
        }
        return result;
    }

    @Transactional("controlTransactionManager")
    public void approve(String id, String admin, String note) {
        Map<String, Object> request = pending(id);
        String username = String.valueOf(request.get("USERNAME"));
        String menuKey = String.valueOf(request.get("MENU_KEY"));
        String serverId = request.get("SERVER_ID") == null ? null : String.valueOf(request.get("SERVER_ID"));
        approverService.requireCanDecide(admin, menuKey, username);

        String type = request.get("REQUEST_TYPE") == null ? "GRANT" : String.valueOf(request.get("REQUEST_TYPE"));
        String grantId;
        if ("REVOKE".equalsIgnoreCase(type)) {
            grantId = accessGrantService.revokePersonalGrant(
                    username, menuKey, serverId, "Revoke request " + id);
        } else {
            grantId = accessGrantService.grantUseForRequest(
                    username, menuKey, serverId, "Approved request " + id);
        }
        int updated = controlJdbcTemplate.update(
                "UPDATE ACCESS_REQUEST SET STATUS = 'APPROVED', APPROVER = ?, APPROVE_NOTE = ?,"
                        + " GRANT_ID = ?, DECIDED_AT = ? WHERE ID = ? AND STATUS = 'PENDING'",
                admin.toUpperCase(), note, grantId, Timestamp.from(Instant.now()), id);
        if (updated == 0) {
            // Someone else decided first: undo the grant we just wrote.
            accessGrantService.revoke(grantId, admin);
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Request already decided: " + id);
        }
        notificationService.notifyUser(username, "权限申请已批准",
                "您申请的菜单 " + menuKey + " 已批准。", "/access");
        log.info("audit access-request-approve admin={} request={} grant={}", admin, id, grantId);
    }

    @Transactional("controlTransactionManager")
    public void reject(String id, String admin, String note) {
        Map<String, Object> request = pending(id);
        String username = String.valueOf(request.get("USERNAME"));
        String menuKey = String.valueOf(request.get("MENU_KEY"));
        approverService.requireCanDecide(admin, menuKey, username);

        int updated = controlJdbcTemplate.update(
                "UPDATE ACCESS_REQUEST SET STATUS = 'REJECTED', APPROVER = ?, APPROVE_NOTE = ?,"
                        + " DECIDED_AT = ? WHERE ID = ? AND STATUS = 'PENDING'",
                admin.toUpperCase(), note, Timestamp.from(Instant.now()), id);
        if (updated == 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Request not pending: " + id);
        }
        notificationService.notifyUser(username, "权限申请已拒绝",
                "您申请的菜单 " + menuKey + " 已被拒绝。", "/access");
        log.info("audit access-request-reject admin={} request={}", admin, id);
    }

    private boolean isWorkZone(Map<String, Object> menu) {
        Object value = menu.get("ZONE");
        return value == null || !StringUtils.hasText(String.valueOf(value))
                || MenuService.ZONE_WORK.equalsIgnoreCase(String.valueOf(value).trim());
    }

    /**
     * A rejected request blocks a new request for the same user and menu
     * until the configured cooldown has elapsed.
     */
    private void requireCooldownElapsed(String user, String menu) {
        int cooldownDays = accessProperties.effectiveRejectCooldownDays();
        if (cooldownDays <= 0) {
            return;
        }
        List<Timestamp> decided = controlJdbcTemplate.queryForList(
                "SELECT DECIDED_AT FROM ACCESS_REQUEST WHERE USERNAME = ? AND MENU_KEY = ?"
                        + " AND STATUS = 'REJECTED' AND DECIDED_AT IS NOT NULL"
                        + " ORDER BY DECIDED_AT DESC",
                Timestamp.class, user, menu);
        if (decided.isEmpty()) {
            return;
        }
        Instant now = Instant.now();
        Instant until = decided.get(0).toInstant().plus(Duration.ofDays(cooldownDays));
        if (now.isBefore(until)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST,
                    "该菜单申请刚被拒绝，冷却期未结束，剩余 " + remainingDays(now, until) + " 天");
        }
    }

    private long remainingDays(Instant now, Instant until) {
        Duration left = Duration.between(now, until);
        long days = left.toDays();
        if (left.minusDays(days).compareTo(Duration.ZERO) > 0) {
            days++;
        }
        return Math.max(1, days);
    }

    private Map<String, Object> pending(String id) {
        List<Map<String, Object>> rows = controlJdbcTemplate.queryForList(
                "SELECT * FROM ACCESS_REQUEST WHERE ID = ? AND STATUS = 'PENDING'", id);
        if (rows.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Request not pending: " + id);
        }
        return rows.get(0);
    }

    private Set<String> personallyBanned(String username, String serverId) {
        Set<String> banned = new HashSet<>();
        for (Map<String, Object> grant : controlDao.personalNoneGrants(username.toUpperCase())) {
            if (GrantScope.appliesToServer(grant, serverId)) {
                banned.add(String.valueOf(grant.get("MENU_KEY")).toUpperCase());
            }
        }
        return banned;
    }

    private boolean hasPersonalGrant(String user, String menuKey, String serverId) {
        for (Map<String, Object> grant : controlDao.personalActiveGrants(user)) {
            if (menuKey.equalsIgnoreCase(String.valueOf(grant.get("MENU_KEY")))
                    && GrantScope.appliesToServer(grant, serverId)) {
                return true;
            }
        }
        return false;
    }
}
