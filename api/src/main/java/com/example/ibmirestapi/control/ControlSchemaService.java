package com.example.ibmirestapi.control;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;

/**
 * Ensures the control schema exists. Statements already applied fail with
 * "table exists" and are skipped (continueOnError).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ControlSchemaService {

    private final JdbcTemplate controlJdbcTemplate;

    @PostConstruct
    public void init() {
        EncodedResource ddl = new EncodedResource(
                new ClassPathResource("db/control/C1__control.sql"), StandardCharsets.UTF_8);
        try {
            DataSource dataSource = controlJdbcTemplate.getDataSource();
            if (dataSource == null) {
                return;
            }
            try (Connection connection = dataSource.getConnection()) {
                ScriptUtils.executeSqlScript(connection, ddl, true, true,
                        ScriptUtils.DEFAULT_COMMENT_PREFIX,
                        ScriptUtils.DEFAULT_STATEMENT_SEPARATOR,
                        "/*", "*/");
            }
            log.info("Control schema checked");
            seedDefaultMenus();
        } catch (Exception e) {
            log.warn("Control schema initialization skipped: {}", e.getMessage());
        }
    }

    private void seedDefaultMenus() {
        Long count = controlJdbcTemplate.queryForObject("SELECT COUNT(*) FROM MENU", Long.class);
        if (count != null && count > 0) {
            return;
        }
        String insert = "INSERT INTO MENU (MENU_KEY, PARENT_KEY, TITLE_KEY, PATH, ICON, SORT_NO, ZONE, ENABLED)"
                + " VALUES (?, NULL, ?, ?, ?, ?, 'WORK', 'Y')";
        controlJdbcTemplate.update(insert, "core.home", "menu.home", "/", "Home", 10);
        controlJdbcTemplate.update(insert, "core.data", "menu.data", "/data", "Folder", 20);
        controlJdbcTemplate.update(insert, "core.query", "menu.query", "/query", "Search", 30);
        controlJdbcTemplate.update(insert, "orders.list", "menu.orders", "/orders", "Tickets", 40);
        controlJdbcTemplate.update(insert, "customers.list", "menu.customers", "/customers", "User", 50);
        controlJdbcTemplate.update(insert, "calendar.manage", "menu.calendar", "/calendar", "Calendar", 60);
        log.info("Seeded default menu rows");
    }
}
