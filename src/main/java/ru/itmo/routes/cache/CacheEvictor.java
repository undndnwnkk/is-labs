package ru.itmo.routes.cache;

import jakarta.annotation.Resource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceUnit;
import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.TransactionSynchronizationRegistry;
import java.util.List;

@ApplicationScoped
public class CacheEvictor {
    @PersistenceUnit(unitName = "routesPU") private EntityManagerFactory emf;
    @Resource private TransactionSynchronizationRegistry transactions;

    public void evict(Class<?>... types) {
        List<Class<?>> entities = List.of(types);
        evictNow(entities);
        if (transactions.getTransactionStatus() != Status.STATUS_ACTIVE) return;
        transactions.registerInterposedSynchronization(new Synchronization() {
            @Override public void beforeCompletion() {}
            @Override public void afterCompletion(int status) { evictNow(entities); }
        });
    }

    private void evictNow(List<Class<?>> entities) {
        entities.forEach(emf.getCache()::evict);
    }
}
