package ru.itmo.routes.cache;

import jakarta.enterprise.context.ApplicationScoped;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

@ApplicationScoped
public class CacheStatisticsSettings {
    static final String VARIABLE = "CACHE_STATS_LOGGING";
    private static final Logger LOG = Logger.getLogger(CacheStatisticsSettings.class.getName());

    private final AtomicBoolean loggingEnabled = new AtomicBoolean(initial(System.getenv(VARIABLE)));

    public boolean isLoggingEnabled() { return loggingEnabled.get(); }

    public void setLoggingEnabled(boolean enabled) {
        if (loggingEnabled.getAndSet(enabled) != enabled) {
            LOG.info(enabled ? "Логирование статистики L2-кэша включено" : "Логирование статистики L2-кэша выключено");
        }
    }

    static boolean initial(String value) {
        return value != null && (value.equalsIgnoreCase("true") || value.equals("1") || value.equalsIgnoreCase("on"));
    }
}
