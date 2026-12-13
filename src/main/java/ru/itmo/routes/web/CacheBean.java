package ru.itmo.routes.web;

import jakarta.enterprise.context.RequestScoped;
import jakarta.faces.application.FacesMessage;
import jakarta.faces.context.FacesContext;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import java.util.List;
import ru.itmo.routes.cache.CacheAdministration;
import ru.itmo.routes.cache.CacheStatisticsService;
import ru.itmo.routes.cache.CacheStatisticsSettings;
import ru.itmo.routes.cache.CacheUsage;
import ru.itmo.routes.persistence.DatabasePool;

@Named
@RequestScoped
public class CacheBean {
    @Inject private CacheStatisticsService statistics;
    @Inject private CacheStatisticsSettings settings;
    @Inject private CacheAdministration administration;

    public DatabasePool.PoolState getPool() { return DatabasePool.state(); }
    public CacheUsage getTotal() { return statistics.total(); }
    public List<CacheStatisticsService.RegionUsage> getRegions() { return statistics.regions(); }
    public boolean isLoggingEnabled() { return settings.isLoggingEnabled(); }
    public boolean isAdmin() { return FacesContext.getCurrentInstance().getExternalContext().isUserInRole("admin"); }

    public String percent(double value) { return "%.1f%%".formatted(value * 100); }

    public void toggleLogging() {
        run(() -> administration.setLogging(!settings.isLoggingEnabled()),
                settings.isLoggingEnabled() ? "Логирование статистики выключено" : "Логирование статистики включено");
    }

    public void resetStatistics() { run(administration::resetStatistics, "Статистика сброшена"); }

    public void evictAll() { run(administration::evictAll, "Кэш очищен"); }

    private void run(Runnable action, String success) {
        FacesContext context = FacesContext.getCurrentInstance();
        try {
            action.run();
            context.addMessage(null, new FacesMessage(FacesMessage.SEVERITY_INFO, success, null));
        } catch (RuntimeException exception) {
            context.addMessage(null, new FacesMessage(FacesMessage.SEVERITY_ERROR, "Действие доступно только администратору", null));
        }
    }
}
