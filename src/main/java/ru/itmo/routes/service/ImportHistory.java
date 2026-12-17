package ru.itmo.routes.service;

import jakarta.annotation.Resource;
import jakarta.annotation.security.DeclareRoles;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.SessionContext;
import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import ru.itmo.routes.domain.ImportOperation;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.hibernate.LockOptions;

@Stateless
@DeclareRoles({"user", "admin"})
@RolesAllowed({"user", "admin"})
@TransactionAttribute(TransactionAttributeType.REQUIRES_NEW)
public class ImportHistory {
    @PersistenceContext(unitName = "routesPU") private EntityManager em;
    @Resource private SessionContext caller;

    public Long start(String fileName, long fileSize) {
        ImportOperation operation = new ImportOperation(caller.getCallerPrincipal().getName(), fileName, fileSize);
        em.persist(operation);
        return operation.getId();
    }

    @TransactionAttribute(TransactionAttributeType.MANDATORY)
    public ImportOperation owned(Long id) {
        ImportOperation operation = locked(id);
        if (!operation.getOwner().equals(caller.getCallerPrincipal().getName())) {
            throw new IllegalArgumentException("Операция импорта не найдена");
        }
        return operation;
    }

    public ImportOperation fail(Long id, String message) {
        ImportOperation operation = owned(id);
        operation.fail(message);
        return operation;
    }

    public ImportOperation downloadable(Long id) {
        ImportOperation operation = em.find(ImportOperation.class, id);
        if (operation == null || !operation.isDownloadable()) return null;
        return caller.isCallerInRole("admin") || operation.getOwner().equals(caller.getCallerPrincipal().getName())
                ? operation : null;
    }

    public List<ImportOperation> all() {
        boolean admin = caller.isCallerInRole("admin");
        return em.createQuery("select i from ImportOperation i where :admin = true or i.owner = :owner order by i.id desc",
                        ImportOperation.class)
                .setParameter("admin", admin)
                .setParameter("owner", caller.getCallerPrincipal().getName()).getResultList();
    }

    @PermitAll
    public List<Long> pending() {
        return em.createQuery("""
                select i.id from ImportOperation i
                where i.status = COMMITTING or (i.status = FAILED and i.objectKey is not null)
                   or (i.status in (RUNNING, PREPARED) and i.startedAt < :cutoff)
                order by i.id
                """, Long.class)
                .setParameter("cutoff", LocalDateTime.now().minusSeconds(30)).getResultList();
    }

    @PermitAll
    public List<ImportOperation> failed(List<Long> ids) {
        return em.createQuery("select i from ImportOperation i where i.status = FAILED and i.id in :ids", ImportOperation.class)
                .setParameter("ids", ids).getResultList();
    }

    @PermitAll
    public ImportOperation recover(Long id) {
        ImportOperation operation = em.find(ImportOperation.class, id, LockModeType.PESSIMISTIC_WRITE,
                Map.of("jakarta.persistence.lock.timeout", LockOptions.SKIP_LOCKED));
        if (operation == null) return null;
        operation.fail("Импорт прерван до фиксации в базе данных");
        return operation;
    }

    @PermitAll
    public ImportOperation finish(Long id) {
        ImportOperation operation = locked(id);
        operation.finish();
        return operation;
    }

    private ImportOperation locked(Long id) {
        ImportOperation operation = em.find(ImportOperation.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (operation == null) throw new IllegalArgumentException("Операция импорта не найдена");
        return operation;
    }
}
