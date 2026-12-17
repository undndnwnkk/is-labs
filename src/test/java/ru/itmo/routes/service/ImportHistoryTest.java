package ru.itmo.routes.service;

import jakarta.ejb.SessionContext;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import ru.itmo.routes.domain.ImportOperation;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.security.Principal;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImportHistoryTest {
    @Test
    void anotherUserCannotCompleteOrFailAnImportEvenWhenTheIdIsKnown() throws Exception {
        ImportOperation operation = operation();
        ImportHistory history = history("bob", operation);

        assertThatThrownBy(() -> history.fail(1L, "failed")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> history.owned(1L)).isInstanceOf(IllegalArgumentException.class);
        assertThat(operation.getStatus()).isEqualTo(ImportOperation.Status.RUNNING);
        assertThat(operation.getAddedCount()).isNull();
    }

    @Test
    void lateFailureCannotUndoTheOwnersCommitOrSuccess() throws Exception {
        ImportOperation operation = operation();
        ImportHistory history = history("alice", operation);

        history.owned(1L).prepare();
        history.owned(1L).commit(2);
        assertThat(history.fail(1L, "error").getStatus()).isEqualTo(ImportOperation.Status.COMMITTING);
        history.finish(1L);
        assertThat(history.fail(1L, "error").getStatus()).isEqualTo(ImportOperation.Status.SUCCESS);
        assertThat(operation.getAddedCount()).isEqualTo(2);
        assertThat(operation.getError()).isNull();
    }

    @Test
    void failedOperationHasNoAddedCountOrDownload() throws Exception {
        ImportHistory history = history("alice", operation());
        ImportOperation failed = history.fail(1L, "error");
        assertThat(failed.getAddedCount()).isNull();
        assertThat(failed.getStatus()).isEqualTo(ImportOperation.Status.FAILED);
        assertThat(history.downloadable(1L)).isNull();
    }

    @Test
    void onlyOwnerAndAdminCanDownloadAfterPublication() throws Exception {
        ImportOperation operation = operation();
        ImportHistory owner = history("alice", operation);
        ImportHistory admin = history("admin2", operation);
        operation.prepare();
        operation.commit(2);
        assertThat(owner.downloadable(1L)).isNull();
        assertThat(admin.downloadable(1L)).isNull();

        owner.finish(1L);
        assertThat(owner.downloadable(1L)).isSameAs(operation);
        assertThat(admin.downloadable(1L)).isSameAs(operation);
        assertThat(history("bob", operation).downloadable(1L)).isNull();
    }

    @Test
    void legacySuccessWithoutAFileIsNotDownloadable() throws Exception {
        ImportOperation legacy = new ImportOperation();
        inject(legacy, "owner", "alice");
        inject(legacy, "status", ImportOperation.Status.SUCCESS);
        assertThat(history("alice", legacy).downloadable(1L)).isNull();
    }

    @Test
    void unknownOperationIsRejected() throws Exception {
        assertThatThrownBy(() -> history("alice", null).owned(1L))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Операция импорта не найдена");
        assertThat(history("alice", null).downloadable(1L)).isNull();
    }

    private static ImportOperation operation() throws Exception {
        ImportOperation operation = new ImportOperation("alice", "routes.json", 123);
        inject(operation, "id", 1L);
        return operation;
    }

    private static ImportHistory history(String username, ImportOperation operation) throws Exception {
        ImportHistory history = new ImportHistory();
        EntityManager em = (EntityManager) Proxy.newProxyInstance(EntityManager.class.getClassLoader(),
                new Class<?>[]{EntityManager.class}, (proxy, method, args) -> {
                    if (method.getName().equals("find")) return operation;
                    throw new UnsupportedOperationException(method.getName());
                });
        SessionContext context = (SessionContext) Proxy.newProxyInstance(SessionContext.class.getClassLoader(),
                new Class<?>[]{SessionContext.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getCallerPrincipal")) return (Principal) () -> username;
                    if (method.getName().equals("isCallerInRole")) return username.equals("admin2") && args[0].equals("admin");
                    throw new UnsupportedOperationException(method.getName());
                });
        inject(history, "em", em);
        inject(history, "caller", context);
        return history;
    }

    private static void inject(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
