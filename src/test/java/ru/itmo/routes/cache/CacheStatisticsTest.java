package ru.itmo.routes.cache;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class CacheStatisticsTest {
    @Test
    void countsOnlyWhileProbeIsActive() {
        CacheCounter counter = new CacheCounter();
        counter.cacheGetEnd(true);
        counter.cacheGetEnd(true);
        counter.cacheGetEnd(false);
        CacheUsage usage = counter.stop();
        counter.cacheGetEnd(true);
        assertThat(usage).isEqualTo(new CacheUsage(2, 1, 0));
        assertThat(counter.stop()).isEqualTo(usage);
    }

    @Test
    void computesDeltaAndHitRatio() {
        CacheUsage delta = new CacheUsage(10, 5, 7).minus(new CacheUsage(7, 4, 7));
        assertThat(delta).isEqualTo(new CacheUsage(3, 1, 0));
        assertThat(delta.hitRatio()).isEqualTo(0.75);
        assertThat(CacheUsage.NONE.hitRatio()).isZero();
        assertThat(delta.format()).isEqualTo("hits=3, misses=1, puts=0, hit ratio=75.0%");
        assertThat(delta.formatReads()).isEqualTo("hits=3, misses=1, hit ratio=75.0%");
    }

    @Test
    void formatsLogLineForInvocationAndGlobalCounters() {
        String line = CacheStatisticsInterceptor.message("RouteService.find", false, new CacheUsage(1, 0, 0),
                new CacheUsage(2, 1, 1), new CacheUsage(40, 10, 12));
        assertThat(line).startsWith("[L2] RouteService.find: вызов {hits=1, misses=0, hit ratio=100.0%}")
                .contains("всего {hits=40, misses=10, puts=12, hit ratio=80.0%}");
        assertThat(CacheStatisticsInterceptor.message("LocationService.all", true, null, CacheUsage.NONE, CacheUsage.NONE))
                .contains("(ошибка)").contains("вне транзакции");
    }

    @Test
    void readsInitialLoggingFlagFromEnvironmentValue() {
        assertThat(CacheStatisticsSettings.initial(null)).isFalse();
        assertThat(CacheStatisticsSettings.initial("TRUE")).isTrue();
        assertThat(CacheStatisticsSettings.initial("1")).isTrue();
        assertThat(CacheStatisticsSettings.initial("off")).isFalse();
    }
}
