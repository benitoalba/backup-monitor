-- The same table as in schema-postgresql.sql. Oracle has no BIGINT: a NUMBER of 19 digits
-- holds the same values.
CREATE TABLE IF NOT EXISTS backup_result (
    id               NUMBER(19) GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    server           VARCHAR2(64) NOT NULL,
    job              VARCHAR2(64) NOT NULL,
    status           VARCHAR2(10) NOT NULL CHECK (status IN ('success', 'failed')),
    size_bytes       NUMBER(19) NOT NULL CHECK (size_bytes >= 0),
    duration_seconds NUMBER(19) NOT NULL CHECK (duration_seconds >= 0),
    checksum         VARCHAR2(64),
    received_at      TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS backup_result_latest
    ON backup_result (server, job, status, received_at DESC);
