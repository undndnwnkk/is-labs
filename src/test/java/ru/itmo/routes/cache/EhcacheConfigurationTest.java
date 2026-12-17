package ru.itmo.routes.cache;

import java.util.Arrays;
import javax.cache.Cache;
import javax.cache.CacheManager;
import javax.cache.Caching;
import javax.cache.spi.CachingProvider;
import org.ehcache.jsr107.EhcacheCachingProvider;
import org.junit.jupiter.api.Test;
import ru.itmo.routes.domain.Location;
import ru.itmo.routes.domain.Route;
import static org.assertj.core.api.Assertions.assertThat;

class EhcacheConfigurationTest {
    @Test
    void definesRegionForEveryCachedEntityAndKeepsEntriesBeyondHeapInOffheap() throws Exception {
        CachingProvider provider = Caching.getCachingProvider(EhcacheCachingProvider.class.getName());
        try (CacheManager manager = provider.getCacheManager(getClass().getResource("/ehcache.xml").toURI(),
                getClass().getClassLoader())) {
            for (Class<?> entity : new Class<?>[]{Route.class, Location.class}) {
                assertThat(entity.isAnnotationPresent(jakarta.persistence.Cacheable.class)).isTrue();
                Cache<Object, Object> cache = manager.getCache("routes." + entity.getName());
                assertThat(cache).as(entity.getName()).isNotNull();
                for (int i = 0; i < 5000; i++) cache.put(i, new int[]{i});
                assertThat(Arrays.stream(new int[]{0, 1, 4999}).allMatch(i -> cache.get(i) != null)).isTrue();
            }
        }
    }
}
