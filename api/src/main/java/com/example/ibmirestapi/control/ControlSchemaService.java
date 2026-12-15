package com.example.ibmirestapi.control;

import com.example.ibmirestapi.config.ControlProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.FileCopyUtils;

import javax.annotation.PostConstruct;
import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Creates and upgrades the control schema.
 *
 * <p>Migrations are versioned SQL scripts ({@code V<number>__<description>.sql})
 * from {@code app.control.migration-location}. Applied versions are recorded
 * in {@code SCHEMA_VERSION}; each script runs in its own control-database
 * transaction, so a failing script is rolled back and never recorded.
 *
 * <p>Databases created before versioning contain the baseline tables but no
 * {@code SCHEMA_VERSION} rows. They are detected and the baseline is marked as
 * applied before the remaining migrations run.
 */
@Slf4j
@Service
public class ControlSchemaService {

    static final String SCHEMA_VERSION_TABLE = "SCHEMA_VERSION";
    private static final Pattern MIGRATION_FILE = Pattern.compile("^V(\\d+)__(.+)\\.sql$");
    private static final String[] CORE_TABLES = {"IBMI_SERVER", "MENU"};
    private static final int MAX_DESCRIPTION = 200;

    private final JdbcTemplate controlJdbcTemplate;
    private final PlatformTransactionManager controlTransactionManager;
    private final AccessEpochService accessEpochService;
    private final ControlProperties controlProperties;
    private final ResourcePatternResolver resources = new PathMatchingResourcePatternResolver();

    public ControlSchemaService(JdbcTemplate controlJdbcTemplate,
                                @Qualifier("controlTransactionManager")
                                PlatformTransactionManager controlTransactionManager,
                                AccessEpochService accessEpochService,
                                ControlProperties controlProperties) {
        this.controlJdbcTemplate = controlJdbcTemplate;
        this.controlTransactionManager = controlTransactionManager;
        this.accessEpochService = accessEpochService;
        this.controlProperties = controlProperties;
    }

    @PostConstruct
    public void init() {
        try {
            ensureSchemaVersionTable();
            if (markLegacyBaselineIfNeeded()) {
                log.info("Existing control schema detected; marked baseline V1 as applied");
            }
            if (!applyPendingMigrations()) {
                return;
            }
            seedDefaultMenus();
            accessEpochService.ensureRow();
            log.info("Control schema is at version {}", currentVersion());
        } catch (Exception e) {
            log.warn("Control schema initialization skipped: {}", rootMessage(e));
        }
    }

    private void ensureSchemaVersionTable() {
        if (tableExists(SCHEMA_VERSION_TABLE)) {
            return;
        }
        controlJdbcTemplate.execute("CREATE TABLE " + SCHEMA_VERSION_TABLE + " ("
                + "VERSION INT NOT NULL PRIMARY KEY,"
                + "APPLIED_AT TIMESTAMP NOT NULL,"
                + "DESCRIPTION VARCHAR(200))");
        log.info("Created {} table", SCHEMA_VERSION_TABLE);
    }

    /**
     * A pre-versioning database already has the baseline tables: mark V1 as
     * applied instead of re-running its CREATE statements.
     *
     * @return true when a legacy baseline was detected
     */
    private boolean markLegacyBaselineIfNeeded() {
        if (currentVersion() > 0) {
            return false;
        }
        for (String table : CORE_TABLES) {
            if (tableExists(table)) {
                recordVersion(1, "baseline (existing control database)");
                return true;
            }
        }
        return false;
    }

    /**
     * Runs every migration that is not recorded yet, in version order.
     *
     * @return false when a migration failed (it is then rolled back and the
     *         remaining migrations are left for the next start)
     */
    private boolean applyPendingMigrations() {
        List<Migration> migrations = loadMigrations();
        Set<Integer> applied = appliedVersions();
        for (Migration migration : migrations) {
            if (applied.contains(migration.version)) {
                continue;
            }
            if (!apply(migration)) {
                return false;
            }
        }
        return true;
    }

    private List<Migration> loadMigrations() {
        String location = controlProperties.getMigrationLocation();
        String pattern = location.contains("*") || location.endsWith(".sql") ? location : location + "/*.sql";
        List<Migration> migrations = new ArrayList<>();
        Set<Integer> versions = new HashSet<>();
        try {
            for (Resource resource : resources.getResources(pattern)) {
                String filename = resource.getFilename();
                if (filename == null) {
                    continue;
                }
                Matcher matcher = MIGRATION_FILE.matcher(filename);
                if (!matcher.matches()) {
                    continue;
                }
                int version = Integer.parseInt(matcher.group(1));
                if (!versions.add(version)) {
                    throw new IllegalStateException("Duplicate control schema migration version " + version);
                }
                migrations.add(new Migration(version, filename,
                        matcher.group(2).replace('_', ' '), resource));
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read control schema migrations from " + pattern, e);
        }
        migrations.sort(Comparator.comparingInt(migration -> migration.version));
        return migrations;
    }

    private boolean apply(Migration migration) {
        TransactionTemplate transaction = new TransactionTemplate(controlTransactionManager);
        try {
            transaction.executeWithoutResult(status -> executeScript(migration));
            log.info("Applied control schema migration {} ({})", migration.name, migration.description);
            return true;
        } catch (Exception e) {
            log.warn("Control schema migration {} failed and was rolled back: {}",
                    migration.name, rootMessage(e));
            return false;
        }
    }

    private void executeScript(Migration migration) {
        DataSource dataSource = controlJdbcTemplate.getDataSource();
        if (dataSource == null) {
            throw new IllegalStateException("Control datasource is not available");
        }
        Connection connection = DataSourceUtils.getConnection(dataSource);
        try {
            for (String statement : statementsOf(migration)) {
                executeStatement(connection, migration, statement);
            }
            controlJdbcTemplate.update(
                    "INSERT INTO " + SCHEMA_VERSION_TABLE
                            + " (VERSION, APPLIED_AT, DESCRIPTION) VALUES (?,?,?)",
                    migration.version, Timestamp.valueOf(LocalDateTime.now()),
                    truncate(migration.description, MAX_DESCRIPTION));
        } finally {
            DataSourceUtils.releaseConnection(connection, dataSource);
        }
    }

    private List<String> statementsOf(Migration migration) {
        try {
            EncodedResource encoded = new EncodedResource(migration.resource, StandardCharsets.UTF_8);
            String script = FileCopyUtils.copyToString(encoded.getReader());
            List<String> statements = new ArrayList<>();
            ScriptUtils.splitSqlScript(script, ScriptUtils.DEFAULT_STATEMENT_SEPARATOR, statements);
            return statements;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read migration " + migration.name, e);
        }
    }

    private void executeStatement(Connection connection, Migration migration, String sql) {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException e) {
            if (alreadyApplied(e)) {
                log.info("Statement already applied in {}, skipping: {}", migration.name, firstLine(sql));
                return;
            }
            throw new IllegalStateException(
                    "Statement failed in " + migration.name + ": " + firstLine(sql), e);
        }
    }

    /**
     * Re-running a migration must not fail just because its DDL was already
     * applied before (legacy databases, or a manually deleted version row).
     * Duplicate columns are therefore treated as done: Db2 for i reports
     * SQLSTATE 42711, H2 42S21 / error 42121.
     */
    private boolean alreadyApplied(SQLException e) {
        String state = e.getSQLState();
        return "42711".equals(state) || "42S21".equals(state) || e.getErrorCode() == 42121;
    }

    private void recordVersion(int version, String description) {
        controlJdbcTemplate.update(
                "INSERT INTO " + SCHEMA_VERSION_TABLE
                        + " (VERSION, APPLIED_AT, DESCRIPTION) VALUES (?,?,?)",
                version, Timestamp.valueOf(LocalDateTime.now()), truncate(description, MAX_DESCRIPTION));
    }

    private Set<Integer> appliedVersions() {
        return new HashSet<>(controlJdbcTemplate.queryForList(
                "SELECT VERSION FROM " + SCHEMA_VERSION_TABLE, Integer.class));
    }

    private int currentVersion() {
        Integer version = controlJdbcTemplate.queryForObject(
                "SELECT MAX(VERSION) FROM " + SCHEMA_VERSION_TABLE, Integer.class);
        return version == null ? 0 : version;
    }

    private boolean tableExists(String table) {
        Boolean exists = controlJdbcTemplate.execute((ConnectionCallback<Boolean>) connection -> {
            try (ResultSet rs = connection.getMetaData()
                    .getTables(connection.getCatalog(), null, table, null)) {
                return rs.next();
            }
        });
        return Boolean.TRUE.equals(exists);
    }

    private String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }

    private String firstLine(String sql) {
        int newline = sql.indexOf('\n');
        return newline < 0 ? sql : sql.substring(0, newline);
    }

    private String rootMessage(Throwable throwable) {
        Throwable cause = throwable;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause.getMessage();
    }

    private void seedDefaultMenus() {
        Long count = controlJdbcTemplate.queryForObject("SELECT COUNT(*) FROM MENU", Long.class);
        if (count == null || count == 0) {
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

        // Idempotent: existing control databases also get new ACTION permissions.
        ensureActionPermission("orders.edit", "orders.list", "orders.action.edit", "Edit", 41);
        ensureActionPermission("orders.delete", "orders.list", "orders.action.delete", "Delete", 42);
        ensureActionPermission("orders.export", "orders.list", "orders.action.export", "Download", 43);
        ensureActionPermission("orders.import", "orders.list", "orders.action.import", "Upload", 44);
        ensureActionPermission("calendar.sync", "calendar.manage", "calendar.action.sync", "Refresh", 61);
        ensureActionPermission("calendar.event", "calendar.manage", "calendar.action.event", "Edit", 62);
    }

    private void ensureActionPermission(String menuKey, String parentKey, String titleKey,
                                        String icon, int sortNo) {
        Long count = controlJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM MENU WHERE MENU_KEY = ?", Long.class, menuKey);
        if (count == null || count == 0) {
            controlJdbcTemplate.update(
                    "INSERT INTO MENU (MENU_KEY, PARENT_KEY, TITLE_KEY, ICON, SORT_NO, ZONE, ENABLED, MENU_TYPE)"
                            + " VALUES (?, ?, ?, ?, ?, 'WORK', 'Y', 'ACTION')",
                    menuKey, parentKey, titleKey, icon, sortNo);
            log.info("Seeded action permission {}", menuKey);
        }
        markWriteRequired(menuKey);
    }

    /**
     * The write-permission flag is metadata, so it is applied for existing
     * rows too. Older/minimal control schemas may not have the column yet.
     */
    private void markWriteRequired(String menuKey) {
        try {
            controlJdbcTemplate.update(
                    "UPDATE MENU SET REQUIRES_WRITE_GROUP = 'Y' WHERE MENU_KEY = ?", menuKey);
        } catch (DataAccessException e) {
            log.debug("MENU.REQUIRES_WRITE_GROUP unavailable for {}: {}", menuKey, e.getMessage());
        }
    }

    private static final class Migration {
        private final int version;
        private final String name;
        private final String description;
        private final Resource resource;

        private Migration(int version, String name, String description, Resource resource) {
            this.version = version;
            this.name = name;
            this.description = description;
            this.resource = resource;
        }
    }
}
