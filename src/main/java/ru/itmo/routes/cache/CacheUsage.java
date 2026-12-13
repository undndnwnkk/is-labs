package ru.itmo.routes.cache;

public record CacheUsage(long hits, long misses, long puts) {
    public static final CacheUsage NONE = new CacheUsage(0, 0, 0);

    public CacheUsage minus(CacheUsage other) {
        return new CacheUsage(hits - other.hits, misses - other.misses, puts - other.puts);
    }

    public double hitRatio() {
        long requests = hits + misses;
        return requests == 0 ? 0 : (double) hits / requests;
    }

    public String formatReads() {
        return "hits=%d, misses=%d, hit ratio=%.1f%%".formatted(hits, misses, hitRatio() * 100);
    }

    public String format() {
        return "hits=%d, misses=%d, puts=%d, hit ratio=%.1f%%".formatted(hits, misses, puts, hitRatio() * 100);
    }
}
