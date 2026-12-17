package ru.itmo.routes.cache;

import java.util.concurrent.atomic.AtomicLong;
import org.hibernate.SessionEventListener;

final class CacheCounter implements SessionEventListener {
    private final AtomicLong hits = new AtomicLong();
    private final AtomicLong misses = new AtomicLong();
    private volatile boolean active = true;

    @Override
    public void cacheGetEnd(boolean hit) {
        if (!active) return;
        if (hit) hits.incrementAndGet();
        else misses.incrementAndGet();
    }

    CacheUsage stop() {
        active = false;
        return new CacheUsage(hits.get(), misses.get(), 0);
    }
}
