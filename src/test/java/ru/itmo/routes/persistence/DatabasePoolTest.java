package ru.itmo.routes.persistence;

import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;

class DatabasePoolTest {
    @Test
    void readsPoolSettingsFromClasspathAndConnectionFromEnvironment() {
        var settings = DatabasePool.settings(Map.of("DB_HOST", "postgres", "DB_PORT", "6543", "DB_NAME", "lab",
                "DB_USER", "student", "DB_PASSWORD", "secret"));
        assertThat(settings.getProperty("jdbcUrl")).isEqualTo("jdbc:postgresql://postgres:6543/lab");
        assertThat(settings.getProperty("username")).isEqualTo("student");
        assertThat(settings.getProperty("password")).isEqualTo("secret");
        assertThat(settings.getProperty("poolName")).isEqualTo("RoutesHikariPool");
        assertThat(settings.getProperty("maximumPoolSize")).isEqualTo("15");
        assertThat(settings.getProperty("transactionIsolation")).isEqualTo("TRANSACTION_READ_COMMITTED");
    }

    @Test
    void usesComposeDefaultsAndAllowsPoolOverrides() {
        var settings = DatabasePool.settings(Map.of("DB_POOL_MAX_SIZE", "30", "DB_POOL_MIN_IDLE", " 3 ",
                "DB_POOL_CONNECTION_TIMEOUT", ""));
        assertThat(settings.getProperty("jdbcUrl")).isEqualTo("jdbc:postgresql://db:5432/routes");
        assertThat(settings.getProperty("maximumPoolSize")).isEqualTo("30");
        assertThat(settings.getProperty("minimumIdle")).isEqualTo("3");
        assertThat(settings.getProperty("connectionTimeout")).isEqualTo("5000");
    }

    @Test
    void settingsAreAcceptedByHikari() {
        var config = new com.zaxxer.hikari.HikariConfig(DatabasePool.settings(Map.of()));
        assertThat(config.getMaximumPoolSize()).isEqualTo(15);
        assertThat(config.getMinimumIdle()).isEqualTo(5);
        assertThat(config.getConnectionTimeout()).isEqualTo(5000);
        assertThat(config.getLeakDetectionThreshold()).isEqualTo(20000);
        assertThat(config.getDataSourceProperties()).containsEntry("ApplicationName", "routes");
    }
}
