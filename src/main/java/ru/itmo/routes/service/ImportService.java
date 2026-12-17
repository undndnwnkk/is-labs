package ru.itmo.routes.service;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.Schedule;
import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;
import ru.itmo.routes.domain.ImportOperation;
import ru.itmo.routes.storage.ImportStorage;
import ru.itmo.routes.storage.StorageException;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

@Stateless
@RolesAllowed({"user", "admin"})
@TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
public class ImportService {
    private static final Logger LOG = Logger.getLogger(ImportService.class.getName());
    @Inject private ImportHistory history;
    @Inject private ImportTransaction transaction;
    @Inject private ImportStorage storage;
    private final ImportFault fault = ImportFault.parse(System.getenv("IMPORT_FAULT"));

    public ImportOperation run(String fileName, byte[] contents) {
        Long id = history.start(fileName, contents.length);
        ImportOperation operation;
        try {
            if (contents.length > ImportParser.MAX_BYTES) throw new IllegalArgumentException("Файл должен быть не больше 1 МиБ");
            transaction.prepare(id, contents);
            fault.check(ImportFault.AFTER_STORAGE_PREPARE);
            operation = transaction.execute(id, contents, fault);
        } catch (RuntimeException exception) {
            LOG.log(Level.WARNING, "Ошибка импорта " + id, exception);
            operation = history.fail(id, failureMessage(exception));
        }
        try {
            if (operation.getStatus() == ImportOperation.Status.COMMITTING) fault.check(ImportFault.AFTER_DB_COMMIT);
            return finish(operation);
        } catch (RuntimeException exception) {
            LOG.log(Level.WARNING, "Завершение импорта " + id + " отложено", exception);
            return operation;
        }
    }

    private ImportOperation finish(ImportOperation operation) {
        if (operation.getStatus() == ImportOperation.Status.COMMITTING) {
            storage.publish(operation.stagingKey(), operation.getObjectKey());
        } else if (operation.getStatus() == ImportOperation.Status.FAILED && operation.getObjectKey() != null) {
            storage.remove(operation.getObjectKey());
        } else {
            return operation;
        }
        return history.finish(operation.getId());
    }

    @Schedule(hour = "*", minute = "*", second = "*/15", persistent = false)
    void recover() {
        List<Long> pending;
        try {
            pending = history.pending();
        } catch (RuntimeException exception) {
            LOG.log(Level.WARNING, "Журнал импорта временно недоступен", exception);
            return;
        }
        for (Long id : pending) {
            try {
                ImportOperation operation = history.recover(id);
                if (operation != null) finish(operation);
            } catch (RuntimeException exception) {
                LOG.log(Level.WARNING, "Не удалось восстановить импорт " + id, exception);
            }
        }
    }

    @Schedule(hour = "*", minute = "*/5", persistent = false)
    void cleanLateUploads() {
        try {
            List<Long> ids = storage.stagedIds();
            if (ids.isEmpty()) return;
            for (ImportOperation operation : history.failed(ids)) storage.remove(operation.stagingKey());
        } catch (RuntimeException exception) {
            LOG.log(Level.WARNING, "Не удалось проверить временные файлы импорта", exception);
        }
    }

    public List<ImportOperation> history() { return history.all(); }
    public ImportOperation downloadable(Long id) { return history.downloadable(id); }

    static String failureMessage(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof StorageException) return cause.getMessage();
            if (cause instanceof IllegalArgumentException && cause.getMessage() != null) return cause.getMessage();
        }
        return "Импорт не выполнен: внутренняя ошибка сервера";
    }
}
