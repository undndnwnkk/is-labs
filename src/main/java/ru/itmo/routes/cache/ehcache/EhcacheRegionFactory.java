package ru.itmo.routes.cache.ehcache;

import java.util.Map;
import javax.cache.Caching;
import javax.cache.spi.CachingProvider;
import org.ehcache.jsr107.EhcacheCachingProvider;
import org.hibernate.cache.jcache.internal.JCacheRegionFactory;

public class EhcacheRegionFactory extends JCacheRegionFactory {
    @Override
    protected CachingProvider getCachingProvider(Map<String, Object> properties) {
        return Caching.getCachingProvider(EhcacheCachingProvider.class.getName(), getClass().getClassLoader());
    }

    @Override
    protected ClassLoader getClassLoader(CachingProvider provider) {
        return getClass().getClassLoader();
    }
}
