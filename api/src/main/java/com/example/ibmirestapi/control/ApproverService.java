package com.example.ibmirestapi.control;

import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.web.dto.ApproverRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Access-request approver list.
 *
 * <p>When at least one enabled approver exists, only an administrator whose
 * username matches an approver row may approve/reject:
 * <ul>
 *   <li>ALL: matches every request;</li>
 *   <li>ZONE: matches when SCOPE_ID equals the menu's ZONE (default WORK);</li>
 *   <li>GROUP: matches when SCOPE_ID is one of the menu's owning groups,
 *       i.e. a GROUP subject holding a grant on that menu. A menu without a
 *       group grant has no owning group, so GROUP approvers do not match.</li>
 * </ul>
 * With no approver configured the previous behaviour (any ibmi.admin) stays.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApproverService {

    public static final String SCOPE_PRIMARY = "PRIMARY";
    public static final String SCOPE_FALLBACK = "FALLBACK";

    private static final Set<String> SCOPE_TYPES = Set.of("ALL", "ZONE", "GROUP");
    private static final String COLUMNS =
            "ID, SCOPE_TYPE, SCOPE_ID, USERNAME, ENABLED, REMARK, CREATED_AT";

    private final JdbcTemplate controlJdbcTemplate;

    public List<Map<String, Object>> list() {
        return controlJdbcTemplate.queryForList(
                        "SELECT " + COLUMNS + " FROM ACCESS_APPROVER"
                                + " ORDER BY SCOPE_TYPE, SCOPE_ID, USERNAME")
                .stream()
                .map(this::toApprover)
                .collect(Collectors.toList());
    }

    public Map<String, Object> create(ApproverRequest request, String admin) {
        if (request == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Request body is required");
        }
        String scopeType = required(request.getScopeType(), "scopeType").toUpperCase();
        if (!SCOPE_TYPES.contains(scopeType)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "scopeType 必须是 ALL、ZONE 或 GROUP");
        }
        String username = required(request.getUsername(), "username").toUpperCase();
        checkLength(username, 80, "username");

        String scopeId;
        if ("ALL".equals(scopeType) && !StringUtils.hasText(request.getScopeId())) {
            scopeId = "*";
        } else {
            scopeId = required(request.getScopeId(), "scopeId").toUpperCase();
        }
        checkLength(scopeId, 128, "scopeId");

        Long duplicate = controlJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ACCESS_APPROVER"
                        + " WHERE SCOPE_TYPE = ? AND SCOPE_ID = ? AND USERNAME = ?",
                Long.class, scopeType, scopeId, username);
        if (duplicate != null && duplicate > 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "审批人已存在");
        }

        String remark = StringUtils.hasText(request.getRemark()) ? request.getRemark().trim() : null;
        checkLength(remark, 255, "remark");

        String id = UUID.randomUUID().toString();
        controlJdbcTemplate.update(
                "INSERT INTO ACCESS_APPROVER"
                        + " (ID, SCOPE_TYPE, SCOPE_ID, USERNAME, ENABLED, REMARK, CREATED_AT)"
                        + " VALUES (?,?,?,?,?,?,?)",
                id, scopeType, scopeId, username, "Y", remark, Timestamp.from(Instant.now()));

        log.info("audit approver-create admin={} scope={}:{} user={}", admin, scopeType, scopeId, username);
        return toApprover(controlJdbcTemplate.queryForMap(
                "SELECT " + COLUMNS + " FROM ACCESS_APPROVER WHERE ID = ?", id));
    }

    public void delete(String id, String admin) {
        int deleted = controlJdbcTemplate.update("DELETE FROM ACCESS_APPROVER WHERE ID = ?", id);
        if (deleted == 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "审批人不存在: " + id);
        }
        log.info("audit approver-delete admin={} approver={}", admin, id);
    }

    /**
     * Scope the given administrator decides under for a menu:
     * PRIMARY when a GROUP scope matches the menu's owning group,
     * FALLBACK when only ZONE/ALL matches, and null when none applies.
     */
    public String scopeFor(String menuKey, String username) {
        String approver = username == null ? "" : username.trim().toUpperCase();
        if (approver.isEmpty()) {
            return null;
        }
        List<Map<String, Object>> approvers = controlJdbcTemplate.queryForList(
                "SELECT SCOPE_TYPE, SCOPE_ID, USERNAME FROM ACCESS_APPROVER WHERE ENABLED = 'Y'");
        if (approvers.isEmpty()) {
            return null;
        }

        String zone = menuZone(menuKey);
        Set<String> groups = menuOwningGroups(menuKey);
        boolean primary = false;
        boolean fallback = false;
        for (Map<String, Object> row : approvers) {
            if (!approver.equalsIgnoreCase(text(row.get("USERNAME")))) {
                continue;
            }
            String scopeType = text(row.get("SCOPE_TYPE"));
            String scopeId = text(row.get("SCOPE_ID"));
            if ("GROUP".equalsIgnoreCase(scopeType)) {
                if (groups.stream().anyMatch(group -> group.equalsIgnoreCase(scopeId))) {
                    primary = true;
                }
            } else if ("ALL".equalsIgnoreCase(scopeType)
                    || ("ZONE".equalsIgnoreCase(scopeType) && zone.equalsIgnoreCase(scopeId))) {
                fallback = true;
            }
        }
        if (primary) {
            return SCOPE_PRIMARY;
        }
        return fallback ? SCOPE_FALLBACK : null;
    }

    /**
     * Enforces the approver list and the "no self approval" rule.
     */
    public void requireCanDecide(String admin, String menuKey, String applicant) {
        String approver = admin == null ? "" : admin.trim().toUpperCase();
        if (applicant != null && approver.equalsIgnoreCase(applicant.trim())) {
            throw new ApiException(ErrorCode.FORBIDDEN, "不能审批自己的申请");
        }

        List<Map<String, Object>> approvers = controlJdbcTemplate.queryForList(
                "SELECT SCOPE_TYPE, SCOPE_ID, USERNAME FROM ACCESS_APPROVER WHERE ENABLED = 'Y'");
        if (approvers.isEmpty()) {
            return;
        }

        String zone = menuZone(menuKey);
        Set<String> groups = menuOwningGroups(menuKey);

        boolean allowed = approvers.stream().anyMatch(row -> {
            if (!approver.equalsIgnoreCase(text(row.get("USERNAME")))) {
                return false;
            }
            String scopeType = text(row.get("SCOPE_TYPE"));
            String scopeId = text(row.get("SCOPE_ID"));
            if ("ALL".equalsIgnoreCase(scopeType)) {
                return true;
            }
            if ("ZONE".equalsIgnoreCase(scopeType)) {
                return zone.equalsIgnoreCase(scopeId);
            }
            if ("GROUP".equalsIgnoreCase(scopeType)) {
                return groups.stream().anyMatch(group -> group.equalsIgnoreCase(scopeId));
            }
            return false;
        });
        if (!allowed) {
            throw new ApiException(ErrorCode.FORBIDDEN, "当前管理员不在该申请的审批人名单中");
        }
    }

    private String menuZone(String menuKey) {
        List<Map<String, Object>> rows = controlJdbcTemplate.queryForList(
                "SELECT ZONE FROM MENU WHERE UPPER(MENU_KEY) = UPPER(?)", menuKey);
        if (rows.isEmpty() || rows.get(0).get("ZONE") == null) {
            return "WORK";
        }
        return String.valueOf(rows.get(0).get("ZONE"));
    }

    private Set<String> menuOwningGroups(String menuKey) {
        return controlJdbcTemplate.queryForList(
                        "SELECT DISTINCT SUBJECT_ID FROM ACCESS_GRANT"
                                + " WHERE SUBJECT_TYPE = 'GROUP' AND UPPER(MENU_KEY) = UPPER(?)",
                        String.class, menuKey)
                .stream()
                .filter(StringUtils::hasText)
                .map(String::toUpperCase)
                .collect(Collectors.toSet());
    }

    private Map<String, Object> toApprover(Map<String, Object> row) {
        Map<String, Object> approver = new LinkedHashMap<>();
        approver.put("id", row.get("ID"));
        approver.put("scopeType", row.get("SCOPE_TYPE"));
        approver.put("scopeId", row.get("SCOPE_ID"));
        approver.put("username", row.get("USERNAME"));
        approver.put("enabled", row.get("ENABLED"));
        approver.put("remark", row.get("REMARK"));
        approver.put("createdAt", row.get("CREATED_AT"));
        return approver;
    }

    private String required(String value, String field) {
        if (!StringUtils.hasText(value)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, field + " 不能为空");
        }
        return value.trim();
    }

    private String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private void checkLength(String value, int max, String field) {
        if (value != null && value.length() > max) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, field + " 长度不能超过 " + max);
        }
    }
}
