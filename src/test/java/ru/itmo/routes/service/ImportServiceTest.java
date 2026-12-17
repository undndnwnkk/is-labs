package ru.itmo.routes.service;

import jakarta.ejb.EJBException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import ru.itmo.routes.domain.ImportOperation;
import ru.itmo.routes.storage.ImportStorage;
import ru.itmo.routes.storage.StorageException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static ru.itmo.routes.domain.ImportOperation.Status.*;

class ImportServiceTest {
    private final byte[] contents = {1, 2, 3};
    private final List<String> calls = new ArrayList<>();
    private final MemoryStorage storage = new MemoryStorage();
    private final RecordingHistory history = new RecordingHistory();
    private final ImportService service = new ImportService();
    private RuntimeException transactionFailure;
    private boolean lostCommitReply;

    @BeforeEach
    void setup() {
        ImportTransaction transaction = new ImportTransaction() {
            @Override public ImportOperation execute(Long id, byte[] bytes, ImportFault fault) {
                calls.add("execute");
                if (transactionFailure != null) throw transactionFailure;
                fault.check(ImportFault.BEFORE_DB_COMMIT);
                history.operation.commit(2);
                if (lostCommitReply) throw new EJBException("connection lost");
                return history.operation;
            }
        };
        inject(transaction, ImportTransaction.class, "history", history);
        inject(transaction, ImportTransaction.class, "storage", storage);
        inject(service, ImportService.class, "history", history);
        inject(service, ImportService.class, "transaction", transaction);
        inject(service, ImportService.class, "storage", storage);
        inject(service, ImportService.class, "fault", ImportFault.NONE);
    }

    @Test
    void recordsFailureAfterTheTransactionalCallHasReturnedAndKeepsRecordNumber() {
        transactionFailure = new EJBException(new IllegalArgumentException("Запись 2: название уже используется"));
        ImportOperation result = service.run("routes.json", contents);
        assertThat(calls).containsExactly("start", "put", "execute", "fail", "remove", "finish");
        assertThat(result.getStatus()).isEqualTo(FAILED);
        assertThat(result.getAddedCount()).isNull();
        assertThat(result.getError()).isEqualTo("Запись 2: название уже используется");
        assertThat(result.getObjectKey()).isNull();
        assertThat(storage.objects).isEmpty();
    }

    @Test
    void usesOperationIdForBothKeysEvenWhenNamesCoincide() {
        ImportOperation first = service.run("маршрут.json", contents);
        assertThat(calls).containsExactly("start", "put", "execute", "publish", "remove", "finish");
        assertThat(first.getStatus()).isEqualTo(SUCCESS);
        assertThat(first.stagingKey()).isEqualTo("staging/1");
        assertThat(first.getFileName()).isEqualTo("маршрут.json");
        assertThat(first.getFileSize()).isEqualTo(3L);
        assertThat(first.getAddedCount()).isEqualTo(2);
        ImportOperation second = service.run("маршрут.json", new byte[]{4});
        assertThat(second.stagingKey()).isEqualTo("staging/2");
        assertThat(storage.objects).containsOnlyKeys("imports/1.json", "imports/2.json");
        assertThat(storage.objects.get(first.getObjectKey())).isEqualTo(contents);
        assertThat(storage.objects.get(second.getObjectKey())).containsExactly(4);
    }

    @Test
    void serverFailureDoesNotExposeInternalDetailsInHistory() {
        transactionFailure = new EJBException("jdbc:postgresql://internal-host secret");
        assertThat(service.run("routes.json", contents).getError()).isEqualTo("Импорт не выполнен: внутренняя ошибка сервера");
    }

    @ParameterizedTest
    @EnumSource(value = ImportFault.class, names = {"AFTER_STORAGE_PREPARE", "BEFORE_DB_COMMIT"})
    void compensatesEveryFaultBeforeDecision(ImportFault point) {
        inject(service, ImportService.class, "fault", point);
        ImportOperation result = service.run("routes.json", contents);
        assertThat(result.getStatus()).isEqualTo(FAILED);
        assertThat(result.getError()).contains("Тестовый сбой");
        assertThat(storage.objects).isEmpty();
        assertThat(calls).doesNotContain("publish");
    }

    @Test
    void recoveryCompletesCommittedImportWithoutRepeatingInserts() {
        inject(service, ImportService.class, "fault", ImportFault.AFTER_DB_COMMIT);
        ImportOperation result = service.run("routes.json", contents);
        assertThat(result.getStatus()).isEqualTo(COMMITTING);
        assertThat(result.isDownloadable()).isFalse();
        assertThat(storage.objects).containsOnlyKeys("staging/1");
        service.recover();
        service.recover();
        assertThat(result.getStatus()).isEqualTo(SUCCESS);
        assertThat(storage.objects).containsOnlyKeys("imports/1.json");
        assertThat(calls).containsOnlyOnce("execute", "publish").doesNotContain("fail");
    }

    @Test
    void lostCommitReplyCannotCauseDeletionOfCommittedFile() {
        lostCommitReply = true;
        ImportOperation result = service.run("routes.json", contents);
        assertThat(result.getStatus()).isEqualTo(SUCCESS);
        assertThat(storage.objects).containsOnlyKeys("imports/1.json");
    }

    @Test
    void failureAfterCopyRetriesDeletionAndPublication() {
        storage.cannotDelete = true;
        ImportOperation result = service.run("routes.json", contents);
        assertThat(result.getStatus()).isEqualTo(COMMITTING);
        assertThat(storage.objects).containsOnlyKeys("staging/1", "imports/1.json");
        storage.cannotDelete = false;
        service.recover();
        assertThat(result.getStatus()).isEqualTo(SUCCESS);
        assertThat(storage.objects).containsOnlyKeys("imports/1.json");
    }

    @Test
    void retriesFinalStatusWhenStagingHasAlreadyBeenDeleted() {
        history.unavailable = true;
        ImportOperation result = service.run("routes.json", contents);
        assertThat(result.getStatus()).isEqualTo(COMMITTING);
        assertThat(storage.objects).containsOnlyKeys("imports/1.json");
        history.unavailable = false;
        service.recover();
        assertThat(result.getStatus()).isEqualTo(SUCCESS);
        assertThat(storage.objects.get(result.getObjectKey())).isEqualTo(contents);
        assertThat(calls).containsOnlyOnce("execute");
    }

    @Test
    void failedUploadIsCleanedEvenIfMinioAcceptedTheBytesBeforeTimeout() {
        storage.putTimeout = true;
        storage.cannotDelete = true;
        ImportOperation result = service.run("routes.json", contents);
        assertThat(result.getStatus()).isEqualTo(FAILED);
        assertThat(result.getError()).contains("MinIO");
        assertThat(calls).doesNotContain("execute");
        assertThat(result.getObjectKey()).isEqualTo("staging/1");
        storage.cannotDelete = false;
        service.recover();
        assertThat(result.getObjectKey()).isNull();
        assertThat(storage.objects).isEmpty();
    }

    @Test
    void lateUploadAfterCompensationIsRemovedOnlyForFailedImports() {
        storage.putTimeout = true;
        service.run("routes.json", contents);
        assertThat(storage.objects).isEmpty();
        storage.objects.put("staging/1", contents);
        storage.objects.put("staging/2", contents);
        service.cleanLateUploads();
        assertThat(storage.objects).containsOnlyKeys("staging/2");
    }

    @Test
    void unavailableJournalLeavesStagingUntilDecisionCanBeRead() {
        transactionFailure = new EJBException("offline");
        history.unavailable = true;
        assertThatThrownBy(() -> service.run("routes.json", contents)).isInstanceOf(EJBException.class);
        assertThat(storage.objects).containsOnlyKeys("staging/1");
        history.unavailable = false;
        service.recover();
        assertThat(history.operation.getStatus()).isEqualTo(FAILED);
        assertThat(storage.objects).isEmpty();
    }

    private class RecordingHistory extends ImportHistory {
        ImportOperation operation;
        boolean unavailable;
        long id;

        @Override public Long start(String fileName, long fileSize) {
            calls.add("start");
            operation = new ImportOperation("alice", fileName, fileSize);
            inject(operation, ImportOperation.class, "id", ++id);
            return id;
        }

        @Override public ImportOperation owned(Long id) { return operation; }
        @Override public ImportOperation fail(Long id, String message) {
            calls.add("fail");
            if (unavailable) throw new EJBException("offline");
            return super.fail(id, message);
        }
        @Override public List<Long> pending() { return List.of(id); }
        @Override public List<ImportOperation> failed(List<Long> ids) {
            return operation.getStatus() == FAILED && ids.contains(id) ? List.of(operation) : List.of();
        }
        @Override public ImportOperation recover(Long id) {
            operation.fail("Прервано");
            return operation;
        }
        @Override public ImportOperation finish(Long id) {
            calls.add("finish");
            if (unavailable) throw new EJBException("offline");
            operation.finish();
            return operation;
        }
    }

    private class MemoryStorage extends ImportStorage {
        final Map<String, byte[]> objects = new HashMap<>();
        boolean putTimeout;
        boolean cannotDelete;

        @Override public List<Long> stagedIds() { return List.of(1L, 2L); }
        @Override public void put(String key, byte[] bytes) {
            calls.add("put");
            objects.put(key, bytes);
            if (putTimeout) throw new StorageException("Недоступен MinIO", null);
        }
        @Override public void publish(String staging, String key) {
            calls.add("publish");
            if (objects.containsKey(staging)) objects.put(key, objects.get(staging));
            assertThat(objects.get(key)).isNotNull();
            remove(staging);
        }
        @Override public void remove(String key) {
            calls.add("remove");
            if (cannotDelete) throw new StorageException("Недоступен MinIO", null);
            objects.remove(key);
        }
    }

    private static void inject(Object target, Class<?> type, String name, Object value) {
        try {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }
}
