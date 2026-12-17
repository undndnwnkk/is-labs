package ru.itmo.routes.cache;

import jakarta.annotation.Resource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceUnit;
import jakarta.transaction.Status;
import jakarta.transaction.TransactionSynchronizationRegistry;
import java.util.Arrays;
import java.util.List;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.stat.CacheRegionStatistics;
import org.hibernate.stat.Statistics;

@ApplicationScoped
public class CacheStatisticsService {
    @PersistenceUnit(unitName = "routesPU") private EntityManagerFactory emf;
    @PersistenceContext(unitName = "routesPU") private EntityManager em;
    @Resource private TransactionSynchronizationRegistry transactions;

    public Probe start() {
        CacheCounter counter = null;
        if (transactions.getTransactionStatus() == Status.STATUS_ACTIVE) {
            counter = new CacheCounter();
            em.unwrap(Session.class).addEventListeners(counter);
        }
        return new Probe(counter, total());
    }

    public CacheUsage total() {
        Statistics statistics = statistics();
        return new CacheUsage(statistics.getSecondLevelCacheHitCount(), statistics.getSecondLevelCacheMissCount(),
                statistics.getSecondLevelCachePutCount());
    }

    public List<RegionUsage> regions() {
        Statistics statistics = statistics();
        return Arrays.stream(statistics.getSecondLevelCacheRegionNames()).sorted().map(name -> {
            CacheRegionStatistics region = statistics.getDomainDataRegionStatistics(name);
            return new RegionUsage(name, new CacheUsage(region.getHitCount(), region.getMissCount(), region.getPutCount()),
                    region.getElementCountInMemory());
        }).toList();
    }

    public boolean isCollecting() { return statistics().isStatisticsEnabled(); }

    void reset() { statistics().clear(); }

    void evictAll() { emf.getCache().evictAll(); }

    private Statistics statistics() { return emf.unwrap(SessionFactory.class).getStatistics(); }

    public record RegionUsage(String name, CacheUsage usage, long elementsInMemory) {}

    public final class Probe {
        private final CacheCounter counter;
        private final CacheUsage before;

        private Probe(CacheCounter counter, CacheUsage before) {
            this.counter = counter;
            this.before = before;
        }

        public CacheUsage invocation() { return counter == null ? null : counter.stop(); }
        public CacheUsage global() { return total().minus(before); }
    }
}
