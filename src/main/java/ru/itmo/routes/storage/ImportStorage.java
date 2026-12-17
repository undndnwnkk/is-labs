package ru.itmo.routes.storage;

import io.minio.BucketExistsArgs;
import io.minio.CopyObjectArgs;
import io.minio.CopySource;
import io.minio.GetObjectArgs;
import io.minio.ListObjectsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.errors.ErrorResponseException;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.Initialized;
import jakarta.enterprise.event.Observes;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

@ApplicationScoped
public class ImportStorage {
    private static final Logger LOG = Logger.getLogger(ImportStorage.class.getName());
    private MinioClient client;
    private String bucket;
    private boolean ready;

    @PostConstruct
    void configure() {
        var env = System.getenv();
        bucket = env.getOrDefault("MINIO_BUCKET", "route-imports");
        client = MinioClient.builder()
                .endpoint(env.getOrDefault("MINIO_ENDPOINT", "http://minio:9000"))
                .credentials(env.getOrDefault("MINIO_ACCESS_KEY", "routes"),
                        env.getOrDefault("MINIO_SECRET_KEY", "routes-minio"))
                .build();
        client.setTimeout(3000, 5000, 5000);
    }

    void start(@Observes @Initialized(ApplicationScoped.class) Object event) {
        try {
            ensureBucket();
        } catch (Exception exception) {
            LOG.log(Level.WARNING, "Не удалось подготовить бакет MinIO, повтор при импорте", exception);
        }
    }

    private synchronized void ensureBucket() throws Exception {
        if (ready) return;
        if (!client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
            client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
        }
        ready = true;
    }

    public void put(String key, byte[] contents) {
        try {
            ensureBucket();
            client.putObject(PutObjectArgs.builder().bucket(bucket).object(key)
                    .stream(new ByteArrayInputStream(contents), contents.length, -1)
                    .contentType("application/json").build());
        } catch (Exception exception) {
            throw new StorageException("Не удалось сохранить файл в MinIO. Повторите импорт позже.", exception);
        }
    }

    public void publish(String staging, String key) {
        try {
            try {
                client.copyObject(CopyObjectArgs.builder().bucket(bucket).object(key)
                        .source(CopySource.builder().bucket(bucket).object(staging).build()).build());
            } catch (ErrorResponseException exception) {
                if (!"NoSuchKey".equals(exception.errorResponse().code())) throw exception;
                client.statObject(StatObjectArgs.builder().bucket(bucket).object(key).build());
            }
        } catch (Exception exception) {
            throw new StorageException("Не удалось перенести файл импорта в MinIO", exception);
        }
        remove(staging);
    }

    public void remove(String key) {
        try {
            client.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(key).build());
        } catch (Exception exception) {
            throw new StorageException("Не удалось удалить временный файл из MinIO", exception);
        }
    }

    public List<Long> stagedIds() {
        List<Long> ids = new ArrayList<>();
        try {
            var objects = client.listObjects(ListObjectsArgs.builder().bucket(bucket).prefix("staging/").build());
            for (var object : objects) {
                String key = object.get().objectName();
                if (!key.matches("staging/[1-9][0-9]*")) continue;
                try {
                    ids.add(Long.parseLong(key.substring("staging/".length())));
                } catch (NumberFormatException ignored) {
                }
            }
            return ids;
        } catch (Exception exception) {
            throw new StorageException("Не удалось проверить временные файлы MinIO", exception);
        }
    }

    public InputStream open(String key) {
        try {
            return client.getObject(GetObjectArgs.builder().bucket(bucket).object(key).build());
        } catch (Exception exception) {
            throw new StorageException("Не удалось получить файл из MinIO", exception);
        }
    }

    @PreDestroy
    void close() {
        try {
            client.close();
        } catch (Exception exception) {
            LOG.log(Level.WARNING, "Не удалось закрыть клиент MinIO", exception);
        }
    }
}
