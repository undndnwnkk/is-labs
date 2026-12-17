package ru.itmo.routes.persistence;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.Properties;

public final class DatabasePool {
    static final String SETTINGS = "/hikari.properties";

    private static HikariDataSource dataSource;

    private DatabasePool() {}

    public static synchronized HikariDataSource dataSource() {
        if (dataSource == null || dataSource.isClosed()) {
            dataSource = new HikariDataSource(new HikariConfig(settings(System.getenv())));
        }
        return dataSource;
    }

    public static synchronized void close() {
        if (dataSource != null) dataSource.close();
        dataSource = null;
    }

    public static synchronized PoolState state() {
        if (dataSource == null || dataSource.isClosed()) return PoolState.EMPTY;
        HikariPoolMXBean pool = dataSource.getHikariPoolMXBean();
        if (pool == null) return PoolState.EMPTY;
        return new PoolState(dataSource.getPoolName(), pool.getActiveConnections(), pool.getIdleConnections(),
                pool.getTotalConnections(), pool.getThreadsAwaitingConnection(), dataSource.getMaximumPoolSize(),
                dataSource.getMinimumIdle(), dataSource.getConnectionTimeout());
    }

    static Properties settings(Map<String, String> environment) {
        Properties properties = new Properties();
        try (InputStream input = DatabasePool.class.getResourceAsStream(SETTINGS)) {
            if (input == null) throw new IllegalStateException("Не найден файл настроек пула " + SETTINGS);
            properties.load(input);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        properties.setProperty("jdbcUrl", "jdbc:postgresql://%s:%s/%s".formatted(
                environment.getOrDefault("DB_HOST", "db"),
                environment.getOrDefault("DB_PORT", "5432"),
                environment.getOrDefault("DB_NAME", "routes")));
        properties.setProperty("username", environment.getOrDefault("DB_USER", "routes"));
        properties.setProperty("password", environment.getOrDefault("DB_PASSWORD", "routes"));
        override(properties, environment, "DB_POOL_MAX_SIZE", "maximumPoolSize");
        override(properties, environment, "DB_POOL_MIN_IDLE", "minimumIdle");
        override(properties, environment, "DB_POOL_CONNECTION_TIMEOUT", "connectionTimeout");
        return properties;
    }

    private static void override(Properties properties, Map<String, String> environment, String variable, String key) {
        String value = environment.get(variable);
        if (value != null && !value.isBlank()) properties.setProperty(key, value.trim());
    }

    public record PoolState(String name, int active, int idle, int total, int waiting, int maximum, int minimumIdle,
                            long connectionTimeout) {
        static final PoolState EMPTY = new PoolState("—", 0, 0, 0, 0, 0, 0, 0);
    }
}
