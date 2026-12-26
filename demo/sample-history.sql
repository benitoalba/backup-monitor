-- Two weeks of invented backups for five servers that don't exist, to see the dashboard and
-- the alerts working. Run it again at any time: it replaces its own rows only.
--
--   docker compose exec db psql -U backup_monitor -d backup_monitor -f /demo/sample-history.sql
--
-- mail-01   its last three backups failed        -> BackupMissing
-- files-01  its last backup is almost empty      -> BackupTooSmall
-- the rest  are fine

BEGIN;

DELETE FROM backup_result
WHERE server IN ('web-01', 'web-02', 'db-01', 'mail-01', 'files-01');

INSERT INTO backup_result (server, job, status, size_bytes, duration_seconds, checksum, received_at)
SELECT server,
       job,
       CASE WHEN failed THEN 'failed' ELSE 'success' END,
       CASE WHEN failed THEN 0 ELSE size_bytes END,
       CASE WHEN failed THEN 4 ELSE 5 + size_bytes / 60000000 END,
       CASE WHEN failed THEN NULL
            ELSE encode(sha256(convert_to(server || job || days_ago, 'UTF8')), 'hex') END,
       now() - days_ago * interval '1 day' - hours_ago * interval '1 hour'
FROM (
    SELECT server, job, hours_ago, days_ago,
           server = 'mail-01' AND days_ago < 3 AS failed,
           CASE WHEN server = 'files-01' AND days_ago = 0 THEN 40000000
                -- It grows a little every day, and goes up and down by up to 3%.
                ELSE (megabytes * 1000000.0 * (1 + (13 - days_ago) * 0.004 + 0.03 * sin(days_ago * 2.4)))::bigint
           END AS size_bytes
    FROM (VALUES ('web-01',   'files',     820, 5),
                 ('web-01',   'database',  310, 5),
                 ('web-02',   'files',     640, 4),
                 ('db-01',    'postgres', 2400, 3),
                 ('mail-01',  'mailboxes', 1750, 2),
                 ('files-01', 'shares',   3100, 1)) AS jobs (server, job, megabytes, hours_ago)
    CROSS JOIN generate_series(0, 13) AS days_ago
) AS history;

COMMIT;
