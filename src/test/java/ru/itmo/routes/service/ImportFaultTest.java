package ru.itmo.routes.service;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImportFaultTest {
    @Test
    void disabledByDefault() {
        assertThat(ImportFault.parse(null)).isEqualTo(ImportFault.NONE);
        assertThat(ImportFault.parse(" ")).isEqualTo(ImportFault.NONE);
        assertThat(ImportFault.parse("none")).isEqualTo(ImportFault.NONE);
    }

    @Test
    void parsesEachPointAndRejectsTypos() {
        assertThat(ImportFault.parse("after-storage-prepare")).isEqualTo(ImportFault.AFTER_STORAGE_PREPARE);
        assertThat(ImportFault.parse(" BEFORE-DB-COMMIT ")).isEqualTo(ImportFault.BEFORE_DB_COMMIT);
        assertThat(ImportFault.parse("after-db-commit")).isEqualTo(ImportFault.AFTER_DB_COMMIT);
        assertThatThrownBy(() -> ImportFault.parse("after-commit")).isInstanceOf(IllegalArgumentException.class);
    }
}
