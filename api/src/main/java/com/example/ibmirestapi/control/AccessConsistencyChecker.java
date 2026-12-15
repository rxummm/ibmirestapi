package com.example.ibmirestapi.control;

import com.example.ibmirestapi.config.AuthProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Startup consistency check of the access-control data.
 *
 * <p>Most problems are only logged as warnings (an existing deployment must
 * still be able to start), but a parent/child ZONE mismatch is refused because
 * it would make the PUBLIC/WORK split ambiguous. When the control database is
 * unavailable the checker only warns.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AccessConsistencyChecker implements ApplicationRunner {

    public static final String PREFIX = "ACCESS CONSISTENCY";
    public static final int PENDING_WARN_DAYS = 7;

    private static final String ZONE_WORK = "WORK";

    private final JdbcTemplate controlJdbcTemplate;
    private final AuthProperties authProperties;

    @Override
    public void run(ApplicationArguments args) {
        Report report;
        try {
            report = inspect();
        } catch (DataAccessException e) {
            log.warn("{}: control database unavailable, checks skipped: {}", PREFIX, e.getMessage());
            return;
        }
        report.getWarnings().forEach(warning -> log.warn("{}: {}", PREFIX, warning));
        if (!report.getErrors().isEmpty()) {
            report.getErrors().forEach(error -> log.error("{}: {}", PREFIX, error));
            throw new IllegalStateException(PREFIX + ": " + String.join("; ", report.getErrors()));
        }
    }

    /**
     * Runs every check against the control database and collects the result.
     * Throws {@link DataAccessException} when the database cannot be read.
     */
    public Report inspect() {
        Report report = new Report();
        List<Map<String, Object>> menus = controlJdbcTemplate.queryForList(
                "SELECT MENU_KEY, PARENT_KEY, ZONE, ENABLED FROM MENU");

        checkMenuZones(menus, report);
        checkGrants(menus, report);
        checkGroupApproverBackups(report);
        checkWorkMenusHaveApprover(menus, report);
        checkStalePendingRequests(report);
        return report;
    }

    private void checkMenuZones(List<Map<String, Object>> menus, Report report) {
        Map<String, Map<String, Object>> byKey = new LinkedHashMap<>();
        menus.forEach(row -> byKey.put(upper(row.get("MENU_KEY")), row));

        for (Map<String, Object> child : menus) {
            String parentKey = text(child.get("PARENT_KEY"));
            if (!StringUtils.hasText(parentKey)) {
                continue;
            }
            Map<String, Object> parent = byKey.get(parentKey.toUpperCase());
            if (parent == null) {
                continue;
            }
            String parentZone = zone(parent);
            String childZone = zone(child);
            if (!parentZone.equals(childZone)) {
                report.getErrors().add("Menu parent/child ZONE mismatch: parent "
                        + parent.get("MENU_KEY") + " (" + parentZone + ") vs child "
                        + child.get("MENU_KEY") + " (" + childZone + ")");
            }
        }
    }

    private void checkGrants(List<Map<String, Object>> menus, Report report) {
        Set<String> menuKeys = new HashSet<>();
        menus.forEach(row -> menuKeys.add(upper(row.get("MENU_KEY"))));

        List<String> grantMenus = controlJdbcTemplate.queryForList(
                "SELECT DISTINCT MENU_KEY FROM ACCESS_GRANT", String.class);
        for (String menuKey : grantMenus) {
            if (menuKey == null || "*".equals(menuKey.trim())) {
                continue;
            }
            if (!menuKeys.contains(menuKey.trim().toUpperCase())) {
                report.getWarnings().add("ACCESS_GRANT references unknown menu: " + menuKey);
            }
        }

        Set<String> configuredGroups = new HashSet<>();
        authProperties.getUserGroups().values()
                .forEach(groups -> groups.forEach(group -> configuredGroups.add(upper(group))));

        List<String> grantGroups = controlJdbcTemplate.queryForList(
                "SELECT DISTINCT SUBJECT_ID FROM ACCESS_GRANT WHERE SUBJECT_TYPE = 'GROUP'",
                String.class);
        for (String group : grantGroups) {
            if (!configuredGroups.contains(upper(group))) {
                report.getWarnings().add("GROUP grant uses unconfigured group: " + group);
            }
        }
    }

    private void checkGroupApproverBackups(Report report) {
        List<Map<String, Object>> rows = controlJdbcTemplate.queryForList(
                "SELECT SCOPE_ID, USERNAME FROM ACCESS_APPROVER"
                        + " WHERE ENABLED = 'Y' AND SCOPE_TYPE = 'GROUP'");
        Map<String, Set<String>> byScope = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            byScope.computeIfAbsent(upper(row.get("SCOPE_ID")), key -> new LinkedHashSet<>())
                    .add(upper(row.get("USERNAME")));
        }
        byScope.forEach((scope, usernames) -> {
            if (usernames.size() == 1) {
                report.getWarnings().add("GROUP approver scope " + scope + " has only one approver ("
                        + usernames.iterator().next() + "), no backup");
            }
        });
    }

    private void checkWorkMenusHaveApprover(List<Map<String, Object>> menus, Report report) {
        List<Map<String, Object>> approvers = controlJdbcTemplate.queryForList(
                "SELECT SCOPE_TYPE, SCOPE_ID, USERNAME FROM ACCESS_APPROVER WHERE ENABLED = 'Y'");
        if (approvers.isEmpty()) {
            return;
        }

        Map<String, Set<String>> owningGroups = new HashMap<>();
        controlJdbcTemplate.queryForList(
                        "SELECT DISTINCT MENU_KEY, SUBJECT_ID FROM ACCESS_GRANT WHERE SUBJECT_TYPE = 'GROUP'")
                .forEach(row -> owningGroups
                        .computeIfAbsent(upper(row.get("MENU_KEY")), key -> new HashSet<>())
                        .add(upper(row.get("SUBJECT_ID"))));

        for (Map<String, Object> menu : menus) {
            if (!"Y".equalsIgnoreCase(text(menu.get("ENABLED"))) || !ZONE_WORK.equals(zone(menu))) {
                continue;
            }
            String menuKey = upper(menu.get("MENU_KEY"));
            Set<String> groups = owningGroups.getOrDefault(menuKey, Collections.emptySet());
            boolean applicable = approvers.stream().anyMatch(row -> {
                String scopeType = text(row.get("SCOPE_TYPE"));
                String scopeId = text(row.get("SCOPE_ID"));
                if ("ALL".equalsIgnoreCase(scopeType)) {
                    return true;
                }
                if ("ZONE".equalsIgnoreCase(scopeType)) {
                    return ZONE_WORK.equalsIgnoreCase(scopeId);
                }
                if ("GROUP".equalsIgnoreCase(scopeType)) {
                    return groups.stream().anyMatch(group -> group.equalsIgnoreCase(scopeId));
                }
                return false;
            });
            if (!applicable) {
                report.getWarnings().add("WORK menu has no applicable approver: " + menuKey);
            }
        }
    }

    private void checkStalePendingRequests(Report report) {
        Timestamp cutoff = Timestamp.from(Instant.now().minus(Duration.ofDays(PENDING_WARN_DAYS)));
        List<Map<String, Object>> rows = controlJdbcTemplate.queryForList(
                "SELECT ID, USERNAME, MENU_KEY, CREATED_AT FROM ACCESS_REQUEST"
                        + " WHERE STATUS = 'PENDING' AND CREATED_AT < ?", cutoff);
        for (Map<String, Object> row : rows) {
            report.getWarnings().add("PENDING request older than " + PENDING_WARN_DAYS
                    + " days: " + row.get("ID") + " (user " + row.get("USERNAME")
                    + ", menu " + row.get("MENU_KEY") + ", created " + row.get("CREATED_AT") + ")");
        }
    }

    private String zone(Map<String, Object> row) {
        String value = text(row.get("ZONE"));
        return StringUtils.hasText(value) ? value.trim().toUpperCase() : ZONE_WORK;
    }

    private String upper(Object value) {
        return text(value).trim().toUpperCase();
    }

    private String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    /**
     * Warnings never stop startup; errors do.
     */
    public static class Report {

        private final List<String> warnings = new ArrayList<>();
        private final List<String> errors = new ArrayList<>();

        public List<String> getWarnings() {
            return warnings;
        }

        public List<String> getErrors() {
            return errors;
        }

        public boolean hasErrors() {
            return !errors.isEmpty();
        }
    }
}
