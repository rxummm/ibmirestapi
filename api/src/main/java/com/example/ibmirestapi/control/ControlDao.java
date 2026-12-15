package com.example.ibmirestapi.control;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Shared read queries against the control database.
 *
 * <p>The most repeated SQL used to be copied across {@link AccessGrantService}
 * and {@link AccessRequestService}; it lives here as constants plus bound
 * parameters. Administration writes stay in the services. More complex
 * reporting queries can move to mapper XML later, where dynamic SQL is easier
 * to read than string concatenation.
 */
@Component
@RequiredArgsConstructor
public class ControlDao {

    private static final String MENU_COLUMNS =
            "MENU_KEY, PARENT_KEY, TITLE_KEY, PATH, ICON, SORT_NO, ZONE, MENU_TYPE, REQUIRES_WRITE_GROUP";

    private static final String ACTIVE_GRANT_SQL =
            "SELECT g.SUBJECT_TYPE, g.SUBJECT_ID, g.MENU_KEY, g.SERVER_ID, g.CAP, m.MENU_TYPE"
                    + " FROM ACCESS_GRANT g LEFT JOIN MENU m ON UPPER(m.MENU_KEY) = UPPER(g.MENU_KEY)"
                    + " WHERE g.STATUS = 'ACTIVE'"
                    + " AND (g.EXPIRY_AT IS NULL OR g.EXPIRY_AT > CURRENT_TIMESTAMP)";

    private static final String PERSONAL_GRANT_SQL =
            "SELECT g.ID, g.MENU_KEY, g.SERVER_ID, g.CAP, m.MENU_TYPE"
                    + " FROM ACCESS_GRANT g LEFT JOIN MENU m ON UPPER(m.MENU_KEY) = UPPER(g.MENU_KEY)"
                    + " WHERE g.SUBJECT_TYPE = 'USER' AND g.SUBJECT_ID = ? AND g.STATUS = 'ACTIVE'";

    private final JdbcTemplate controlJdbcTemplate;

    /**
     * @return enabled menu rows ordered for display, empty when MENU is unavailable
     */
    public List<Map<String, Object>> enabledMenus() {
        try {
            return controlJdbcTemplate.queryForList(
                    "SELECT " + MENU_COLUMNS + " FROM MENU WHERE ENABLED = 'Y' ORDER BY SORT_NO, MENU_KEY");
        } catch (DataAccessException e) {
            return Collections.emptyList();
        }
    }

    /**
     * @return every active, unexpired grant with the menu type and server scope
     */
    public List<Map<String, Object>> activeGrants() {
        try {
            return controlJdbcTemplate.queryForList(ACTIVE_GRANT_SQL);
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

    /**
     * @return active personal NONE grants (a ban wins over every other grant)
     */
    public List<Map<String, Object>> personalNoneGrants(String username) {
        return controlJdbcTemplate.queryForList(PERSONAL_GRANT_SQL + " AND g.CAP = 'NONE'", username);
    }

    /**
     * @return active personal grants that actually allow a menu
     */
    public List<Map<String, Object>> personalActiveGrants(String username) {
        return controlJdbcTemplate.queryForList(PERSONAL_GRANT_SQL + " AND g.CAP <> 'NONE'", username);
    }
}
