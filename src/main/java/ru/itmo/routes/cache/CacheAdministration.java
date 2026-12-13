package ru.itmo.routes.cache;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;
import java.util.logging.Logger;

@Stateless
@RolesAllowed("admin")
@TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
public class CacheAdministration {
    private static final Logger LOG = Logger.getLogger(CacheAdministration.class.getName());

    @Inject private CacheStatisticsSettings settings;
    @Inject private CacheStatisticsService statistics;

    public void setLogging(boolean enabled) { settings.setLoggingEnabled(enabled); }

    public void resetStatistics() {
        statistics.reset();
        LOG.info("Статистика L2-кэша сброшена");
    }

    public void evictAll() {
        statistics.evictAll();
        LOG.info("L2-кэш очищен");
    }
}
