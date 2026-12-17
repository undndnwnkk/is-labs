ALTER TABLE import_operations
    DROP CONSTRAINT import_operations_status_check,
    DROP CONSTRAINT import_operations_check,
    ADD COLUMN object_key VARCHAR(255),
    ADD COLUMN file_name VARCHAR(255),
    ADD COLUMN file_size BIGINT CHECK (file_size >= 0),
    ADD CONSTRAINT import_status CHECK (status IN ('RUNNING', 'PREPARED', 'COMMITTING', 'SUCCESS', 'FAILED')),
    ADD CONSTRAINT import_count CHECK (
        (status IN ('COMMITTING', 'SUCCESS') AND added_count IS NOT NULL AND added_count > 0)
        OR (status NOT IN ('COMMITTING', 'SUCCESS') AND added_count IS NULL)
    ),
    ADD CONSTRAINT import_file CHECK (
        (object_key IS NULL OR (file_name IS NOT NULL AND file_size IS NOT NULL))
        AND (status NOT IN ('PREPARED', 'COMMITTING') OR object_key IS NOT NULL)
    );

CREATE INDEX import_recovery_idx ON import_operations (id)
    WHERE status IN ('RUNNING', 'PREPARED', 'COMMITTING') OR (status = 'FAILED' AND object_key IS NOT NULL);
