package ru.itmo.routes.service;

import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import ru.itmo.routes.domain.ImportOperation;
import ru.itmo.routes.storage.ImportStorage;
import java.util.List;

@Stateless
@TransactionAttribute(TransactionAttributeType.REQUIRES_NEW)
public class ImportTransaction {
    @Inject private LocationService locations;
    @Inject private RouteService routes;
    @Inject private ImportHistory history;
    @Inject private ImportStorage storage;
    @PersistenceContext(unitName = "routesPU") private EntityManager em;

    public void prepare(Long operationId, byte[] contents) {
        ImportOperation operation = history.owned(operationId);
        operation.prepare();
        storage.put(operation.stagingKey(), contents);
    }

    public ImportOperation execute(Long operationId, byte[] contents, ImportFault fault) {
        ImportOperation operation = history.owned(operationId);
        List<ImportParser.Entry> entries = ImportParser.parse(contents);
        for (int i = 0; i < entries.size(); i++) {
            ImportParser.Entry entry = entries.get(i);
            try {
                entry.route().setFromId(locations.create(entry.from()).getId());
                if (entry.to() != null) entry.route().setToId(locations.create(entry.to()).getId());
                routes.create(entry.route());
            } catch (RuntimeException exception) {
                throw new IllegalArgumentException("Запись " + (i + 1) + ": " + ImportService.failureMessage(exception), exception);
            }
        }
        operation.commit(entries.size());
        em.flush();
        fault.check(ImportFault.BEFORE_DB_COMMIT);
        return operation;
    }
}
