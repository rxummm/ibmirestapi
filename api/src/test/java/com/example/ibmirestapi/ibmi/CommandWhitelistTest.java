package com.example.ibmirestapi.ibmi;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CommandWhitelistTest {

    private CommandWhitelist whitelist(String... rules) {
        CommandWhitelist whitelist = new CommandWhitelist();
        whitelist.setAllowed(List.of(rules));
        return whitelist;
    }

    @Test
    void commandNameIsTheFirstTokenInUpperCase() {
        assertThat(whitelist().commandName("  dlyjob   job(123) ")).isEqualTo("DLYJOB");
        assertThat(whitelist().commandName("WRKACTJOB")).isEqualTo("WRKACTJOB");
        assertThat(whitelist().commandName(null)).isEmpty();
        assertThat(whitelist().commandName("   ")).isEmpty();
    }

    @Test
    void emptyWhitelistRejectsEveryCommand() {
        assertThat(whitelist().isAllowed("DLYJOB")).isFalse();
    }

    @Test
    void commandWithoutParameterRuleAllowsAnyParameters() {
        CommandWhitelist whitelist = whitelist("DLYJOB");

        assertThat(whitelist.isAllowed("DLYJOB")).isTrue();
        assertThat(whitelist.isAllowed("dlyjob job(123)")).isTrue();
    }

    @Test
    void unlistedCommandIsRejected() {
        assertThat(whitelist("DLYJOB").isAllowed("WRKACTJOB")).isFalse();
    }

    @Test
    void parameterPrefixIsEnforcedOnTokenBoundaries() {
        CommandWhitelist whitelist = whitelist("WRKACTJOB OUTPUT(*PRINT)");

        assertThat(whitelist.isAllowed("WRKACTJOB OUTPUT(*PRINT)")).isTrue();
        assertThat(whitelist.isAllowed("wrkactjob output(*print) job(1)")).isTrue();
        assertThat(whitelist.isAllowed("WRKACTJOB")).isFalse();
        assertThat(whitelist.isAllowed("WRKACTJOB OUTPUT(*PRINTX)")).isFalse();
        assertThat(whitelist.isAllowed("WRKACTJOB OUTPUT(*PRINT) JOB(1)")).isTrue();
    }

    @Test
    void blankEntriesAreIgnored() {
        assertThat(whitelist("", "   ").isAllowed("DLYJOB")).isFalse();
    }

    @Test
    void blankCommandIsRejected() {
        assertThat(whitelist("DLYJOB").isAllowed("   ")).isFalse();
        assertThat(whitelist("DLYJOB").isAllowed(null)).isFalse();
    }
}
