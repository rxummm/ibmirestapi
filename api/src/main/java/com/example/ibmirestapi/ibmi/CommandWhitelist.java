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
 * Allow-list for CL commands executed through jt400.
 *
 * <p>Entries from the control database ({@code COMMAND_WHITELIST}, only
 * {@code ENABLED = 'Y'}) take priority. When the table is empty or unavailable
 * the configured {@code app.commands.allowed} list is used as a fallback. The
 * control database result is cached by {@link Jt400WhitelistStore} for 30
 * seconds and invalidated on admin changes.
 *
 * <p>Each entry is a command name with an optional parameter prefix:
 * <ul>
 *   <li>{@code DLYJOB} allows DLYJOB with any parameters;</li>
 *   <li>{@code WRKACTJOB OUTPUT(*PRINT)} allows only that parameter prefix.</li>
 * </ul>
 *
 * <p>An empty list rejects every command. The command name is the first token,
 * compared in upper case; the parameter prefix must match on a token boundary.
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.commands")
public class CommandWhitelist {

    private List<String> allowed = new ArrayList<>();

    private Jt400WhitelistStore store;

    /** Spring injects the control-database store; unit tests may leave it unset. */
    @Autowired(required = false)
    public void setStore(Jt400WhitelistStore store) {
        this.store = store;
    }

    /** Returns the upper-case command name (first token) of a command string. */
    public String commandName(String command) {
        String normalized = normalize(command);
        int space = normalized.indexOf(' ');
        return space < 0 ? normalized : normalized.substring(0, space);
    }

    /** Checks a command against the control database, then the configuration. */
    public boolean isAllowed(String command) {
        if (containsControlCharacters(command)) {
            return false;
        }
        String normalized = normalize(command);
        if (normalized.isEmpty()) {
            return false;
        }
        String name = commandName(normalized);
        String parameters = normalized.substring(name.length()).trim();
        for (String entry : patterns()) {
            Rule rule = Rule.parse(entry);
            if (rule == null || !rule.name.equals(name)) {
                continue;
            }
            if (rule.parameters.isEmpty()
                    || parameters.equals(rule.parameters)
                    || parameters.startsWith(rule.parameters + " ")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Rejects NUL, CR and LF: a command must be a single CL statement, and
     * callers must pass server-side constants rather than user input.
     */
    private static boolean containsControlCharacters(String value) {
        if (value == null) {
            return true;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\0' || c == '\r' || c == '\n') {
                return true;
            }
        }
        return false;
    }

    /** Effective patterns: control database when it has enabled rows, else configuration. */
    public List<String> patterns() {
        if (store != null) {
            List<String> database = store.enabledCommands();
            if (!database.isEmpty()) {
                return database;
            }
        }
        return allowed == null ? List.of() : allowed;
    }

    /** Drops the cached control-database patterns (called after admin changes). */
    public void invalidateCache() {
        if (store != null) {
            store.invalidateCommands();
        }
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }

    private static final class Rule {
        private final String name;
        private final String parameters;

        private Rule(String name, String parameters) {
            this.name = name;
            this.parameters = parameters;
        }

        private static Rule parse(String entry) {
            String normalized = normalize(entry);
            if (normalized.isEmpty()) {
                return null;
            }
            int space = normalized.indexOf(' ');
            if (space < 0) {
                return new Rule(normalized, "");
            }
            return new Rule(normalized.substring(0, space), normalized.substring(space + 1));
        }
    }
}
