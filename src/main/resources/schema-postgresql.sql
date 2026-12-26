CREATE TABLE IF NOT EXISTS backup_result (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    server           VARCHAR(64) NOT NULL,
    job              VARCHAR(64) NOT NULL,
    status           VARCHAR(10) NOT NULL CHECK (status IN ('success', 'failed')),
    size_bytes       BIGINT NOT NULL CHECK (size_bytes >= 0),
    duration_seconds BIGINT NOT NULL CHECK (duration_seconds >= 0),
    checksum         VARCHAR(64),
    received_at      TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS backup_result_latest
    ON backup_result (server, job, status, received_at DESC);
