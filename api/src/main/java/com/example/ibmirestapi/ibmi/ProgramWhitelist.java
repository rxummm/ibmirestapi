package com.example.ibmirestapi.ibmi;

import com.example.ibmirestapi.control.Jt400WhitelistStore;
import lombok.Getter;
import lombok.Setter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Allow-list for IBM i programs called through jt400, for example
 * {@code /QSYS.LIB/MYLIB.LIB/MYPGM.PGM}.
 *
 * <p>Entries from the control database ({@code PROGRAM_WHITELIST}, only
 * {@code ENABLED = 'Y'}) take priority. When the table is empty or unavailable
 * the configured {@code app.programs.allowed} list is used as a fallback. The
 * control database result is cached by {@link Jt400WhitelistStore} for 30
 * seconds and invalidated on admin changes.
 *
 * <p>An empty list rejects every program. Paths are compared case-insensitively
 * with forward slashes and a leading slash.
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.programs")
public class ProgramWhitelist {

    private List<String> allowed = new ArrayList<>();

    private Jt400WhitelistStore store;

    /** Spring injects the control-database store; unit tests may leave it unset. */
    @Autowired(required = false)
    public void setStore(Jt400WhitelistStore store) {
        this.store = store;
    }

    /** Checks a program path against the control database, then the configuration. */
    public boolean isAllowed(String programPath) {
        String normalized = normalize(programPath);
        if (normalized.isEmpty()) {
            return false;
        }
        for (String entry : paths()) {
            if (normalized.equals(normalize(entry))) {
                return true;
            }
        }
        return false;
    }

    /** Effective paths: control database when it has enabled rows, else configuration. */
    public List<String> paths() {
        if (store != null) {
            List<String> database = store.enabledPrograms();
            if (!database.isEmpty()) {
                return database;
            }
        }
        return allowed == null ? List.of() : allowed;
    }

    /** Drops the cached control-database paths (called after admin changes). */
    public void invalidateCache() {
        if (store != null) {
            store.invalidatePrograms();
        }
    }

    private static String normalize(String path) {
        if (path == null) {
            return "";
        }
        String value = path.trim().replace('\\', '/');
        if (value.isEmpty()) {
            return "";
        }
        if (!value.startsWith("/")) {
            value = "/" + value;
        }
        return value.toUpperCase(Locale.ROOT);
    }
}
