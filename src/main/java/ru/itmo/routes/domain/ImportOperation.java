package ru.itmo.routes.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.LocalDateTime;

@Entity
@Table(name = "import_operations")
public class ImportOperation implements Serializable {
    public enum Status { RUNNING, PREPARED, COMMITTING, SUCCESS, FAILED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private String owner;

    @Column(name = "started_at", nullable = false, updatable = false)
    private LocalDateTime startedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status;

    @Column(name = "added_count")
    private Integer addedCount;

    @Column(length = 1000)
    private String error;

    @Column(name = "object_key")
    private String objectKey;

    @Column(name = "file_name", updatable = false)
    private String fileName;

    @Column(name = "file_size", updatable = false)
    private Long fileSize;

    public ImportOperation() {}

    public ImportOperation(String owner, String fileName, long fileSize) {
        this.owner = owner;
        this.fileName = fileName;
        this.fileSize = fileSize;
        this.startedAt = LocalDateTime.now();
        this.status = Status.RUNNING;
    }

    public String stagingKey() { return "staging/" + id; }

    public void prepare() {
        if (status != Status.RUNNING) throw new IllegalStateException("Импорт уже подготовлен");
        status = Status.PREPARED;
        objectKey = stagingKey();
    }

    public void commit(int count) {
        if (status != Status.PREPARED) throw new IllegalStateException("Импорт не подготовлен");
        status = Status.COMMITTING;
        objectKey = "imports/" + id + ".json";
        addedCount = count;
    }

    public void fail(String message) {
        if (status != Status.RUNNING && status != Status.PREPARED) return;
        status = Status.FAILED;
        if (fileName != null) objectKey = stagingKey();
        error = message.substring(0, Math.min(message.length(), 1000));
    }

    public void finish() {
        if (status == Status.COMMITTING) status = Status.SUCCESS;
        if (status == Status.FAILED) objectKey = null;
    }

    public boolean isDownloadable() { return status == Status.SUCCESS && objectKey != null; }
    public String getFileName() { return fileName; }
    public Long getFileSize() { return fileSize; }
    public String getObjectKey() { return objectKey; }
    public Long getId() { return id; }
    public String getOwner() { return owner; }
    public LocalDateTime getStartedAt() { return startedAt; }
    public Status getStatus() { return status; }
    public Integer getAddedCount() { return addedCount; }
    public String getError() { return error; }
}
