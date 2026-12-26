-- One row per server and job, with everything /metrics needs.
-- "recency" numbers the results of each job from newest (1) to oldest, separately for
-- successful and failed ones. Number 1 is the last backup and numbers 2 to 11 are the
-- ten before it, whose median is the usual size.
WITH ranked AS (
    SELECT server, job, status, size_bytes, duration_seconds, received_at,
           ROW_NUMBER() OVER (
               PARTITION BY server, job, status
               ORDER BY received_at DESC, id DESC) AS recency
    FROM backup_result
)
SELECT server,
       job,
       MAX(CASE WHEN status = 'success' AND recency = 1 THEN received_at END) AS last_success_at,
       MAX(CASE WHEN status = 'failed' AND recency = 1 THEN received_at END) AS last_failure_at,
       MAX(CASE WHEN status = 'success' AND recency = 1 THEN size_bytes END) AS last_size_bytes,
       MAX(CASE WHEN status = 'success' AND recency = 1 THEN duration_seconds END) AS last_duration_seconds,
       COUNT(CASE WHEN status = 'success' AND recency BETWEEN 2 AND 11 THEN 1 END) AS earlier_successes,
       PERCENTILE_CONT(0.5) WITHIN GROUP (
           ORDER BY CASE WHEN status = 'success' AND recency BETWEEN 2 AND 11 THEN size_bytes END
       ) AS median_size_bytes
FROM ranked
GROUP BY server, job
ORDER BY server, job
