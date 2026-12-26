package io.github.benitoalba.backupmonitor;

import java.time.Instant;

/** The current state of one backup job on one server. A null field means "no data yet". */
public record JobSummary(
        String server,
        String job,
        Instant lastSuccessAt,
        Instant lastFailureAt,
        Long lastSizeBytes,
        Long lastDurationSeconds,
        Double usualSizeBytes) {

    public boolean lastReportWasGood() {
        if (lastSuccessAt == null) {
            return false;
        }
        return lastFailureAt == null || lastSuccessAt.isAfter(lastFailureAt);
    }
}
