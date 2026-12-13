package ru.itmo.routes.cache;

import jakarta.annotation.Priority;
import jakarta.inject.Inject;
import jakarta.interceptor.AroundInvoke;
import jakarta.interceptor.Interceptor;
import jakarta.interceptor.InvocationContext;
import java.io.Serializable;
import java.util.logging.Logger;

@Interceptor
@CacheStatisticsLogged
@Priority(Interceptor.Priority.APPLICATION)
public class CacheStatisticsInterceptor implements Serializable {
    private static final Logger LOG = Logger.getLogger("ru.itmo.routes.cache.L2");

    @Inject private CacheStatisticsSettings settings;
    @Inject private CacheStatisticsService statistics;

    @AroundInvoke
    public Object log(InvocationContext context) throws Exception {
        if (!settings.isLoggingEnabled()) return context.proceed();
        CacheStatisticsService.Probe probe = statistics.start();
        boolean failed = true;
        try {
            Object result = context.proceed();
            failed = false;
            return result;
        } finally {
            CacheUsage invocation = probe.invocation();
            LOG.info(message(context.getMethod().getDeclaringClass().getSimpleName() + "." + context.getMethod().getName(),
                    failed, invocation, probe.global(), statistics.total()));
        }
    }

    static String message(String method, boolean failed, CacheUsage invocation, CacheUsage global, CacheUsage total) {
        return "[L2] %s%s: вызов {%s}, все запросы за время вызова {%s}, всего {%s}".formatted(method,
                failed ? " (ошибка)" : "", invocation == null ? "вне транзакции" : invocation.formatReads(),
                global.format(), total.format());
    }
}
