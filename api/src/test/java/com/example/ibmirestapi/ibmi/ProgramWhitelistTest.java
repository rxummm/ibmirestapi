package com.example.ibmirestapi.ibmi;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ProgramWhitelistTest {

    private ProgramWhitelist whitelist(String... programs) {
        ProgramWhitelist whitelist = new ProgramWhitelist();
        whitelist.setAllowed(List.of(programs));
        return whitelist;
    }

    @Test
    void emptyWhitelistRejectsEveryProgram() {
        assertThat(whitelist().isAllowed("/QSYS.LIB/MYLIB.LIB/MYPGM.PGM")).isFalse();
    }

    @Test
    void exactPathIsAllowedCaseInsensitively() {
        ProgramWhitelist whitelist = whitelist("/QSYS.LIB/MYLIB.LIB/MYPGM.PGM");

        assertThat(whitelist.isAllowed("/QSYS.LIB/MYLIB.LIB/MYPGM.PGM")).isTrue();
        assertThat(whitelist.isAllowed("/qsys.lib/mylib.lib/mypgm.pgm")).isTrue();
    }

    @Test
    void pathIsNormalizedBeforeMatching() {
        ProgramWhitelist whitelist = whitelist("/QSYS.LIB/MYLIB.LIB/MYPGM.PGM");

        assertThat(whitelist.isAllowed("QSYS.LIB/MYLIB.LIB/MYPGM.PGM")).isTrue();
        assertThat(whitelist.isAllowed("\\QSYS.LIB\\MYLIB.LIB\\MYPGM.PGM")).isTrue();
        assertThat(whitelist.isAllowed("  /QSYS.LIB/MYLIB.LIB/MYPGM.PGM  ")).isTrue();
    }

    @Test
    void unlistedProgramIsRejected() {
        ProgramWhitelist whitelist = whitelist("/QSYS.LIB/MYLIB.LIB/MYPGM.PGM");

        assertThat(whitelist.isAllowed("/QSYS.LIB/MYLIB.LIB/OTHER.PGM")).isFalse();
        assertThat(whitelist.isAllowed("")).isFalse();
        assertThat(whitelist.isAllowed(null)).isFalse();
    }
}
