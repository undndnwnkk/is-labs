package ru.itmo.routes.service;

import java.util.Locale;

public enum ImportFault {
    NONE, AFTER_STORAGE_PREPARE, BEFORE_DB_COMMIT, AFTER_DB_COMMIT;

    static ImportFault parse(String value) {
        if (value == null || value.isBlank()) return NONE;
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "none" -> NONE;
            case "after-storage-prepare" -> AFTER_STORAGE_PREPARE;
            case "before-db-commit" -> BEFORE_DB_COMMIT;
            case "after-db-commit" -> AFTER_DB_COMMIT;
            default -> throw new IllegalArgumentException("Неизвестное значение IMPORT_FAULT");
        };
    }

    void check(ImportFault point) {
        if (this == point) throw new BusinessException("Тестовый сбой импорта: " + name().toLowerCase(Locale.ROOT).replace('_', '-'));
    }
}
