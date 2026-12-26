package io.github.benitoalba.backupmonitor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Checks the SQL against a real database: PostgreSQL, and also Oracle in one stage of the pipeline. */
class DatabaseBackupStoreIT {

    private DatabaseBackupStore store;

    @BeforeEach
    void emptyDatabase() throws Exception {
        store = TestDatabase.emptyStore();
    }

    @Test
    void anEmptyDatabaseHasNoJobs() throws Exception {
        assertEquals(List.of(), store.summaries());
    }

    @Test
    void creatingTheTableTwiceKeepsTheData() throws Exception {
        good("web-01", "files", 1_000);
        store.createTable();
        assertEquals(1, store.summaries().size());
    }

    @Test
    void showsTheLastGoodBackup() throws Exception {
        good("web-01", "files", 1_000);
        good("web-01", "files", 2_000);

        JobSummary job = onlySummary();
        assertEquals(2_000L, job.lastSizeBytes());
        assertEquals(12L, job.lastDurationSeconds());
        assertNotNull(job.lastSuccessAt());
        assertTrue(job.lastReportWasGood());
    }

    @Test
    void theUsualSizeIsTheMedianWithoutTheLastBackup() throws Exception {
        for (long size : new long[] {1_000, 1_100, 90_000, 1_200, 10}) {
            good("web-01", "files", size);
        }
        JobSummary job = onlySummary();
        assertEquals(10L, job.lastSizeBytes());
        // Median of 1,000, 1,100, 1,200 and 90,000. The average would be 23,325.
        assertEquals(1_150.0, job.usualSizeBytes());
    }

    @Test
    void theUsualSizeForgetsOldBackups() throws Exception {
        for (int i = 0; i < 20; i++) {
            good("web-01", "files", 1_000);
        }
        for (int i = 0; i < 11; i++) {
            good("web-01", "files", 5_000);
        }
        assertEquals(5_000.0, onlySummary().usualSizeBytes());
    }

    @Test
    void thereIsNoUsualSizeWithLittleHistory() throws Exception {
        for (int i = 0; i < 3; i++) {
            good("web-01", "files", 1_000);
        }
        assertNull(onlySummary().usualSizeBytes());
        good("web-01", "files", 1_000);
        assertEquals(1_000.0, onlySummary().usualSizeBytes());
    }

    @Test
    void aFailureDoesNotReplaceTheLastGoodBackup() throws Exception {
        good("web-01", "files", 1_000);
        failed("web-01", "files");

        JobSummary job = onlySummary();
        assertEquals(1_000L, job.lastSizeBytes());
        assertNotNull(job.lastFailureAt());
        assertFalse(job.lastReportWasGood());
    }

    @Test
    void aJobThatHasOnlyFailedHasNoLastSuccess() throws Exception {
        failed("web-01", "files");
        assertNull(onlySummary().lastSuccessAt());
        assertNull(onlySummary().lastSizeBytes());
    }

    @Test
    void keepsServersAndJobsApart() throws Exception {
        good("web-01", "files", 1_000);
        good("web-01", "database", 2_000);
        good("web-02", "files", 3_000);

        List<Long> sizes = store.summaries().stream().map(JobSummary::lastSizeBytes).toList();
        assertEquals(List.of(2_000L, 1_000L, 3_000L), sizes);
    }

    @Test
    void storesSizesOfManyTerabytes() throws Exception {
        long fiveTerabytes = 5_000_000_000_000L;
        good("nas-01", "files", fiveTerabytes);
        assertEquals(fiveTerabytes, onlySummary().lastSizeBytes());
    }

    @Test
    void theDatabaseAlsoRejectsBadData() {
        var wrongStatus = new BackupResult("web-01", "files", "unknown", 1L, 1L, null);
        assertThrows(SQLException.class, () -> store.save(wrongStatus));
    }

    private JobSummary onlySummary() throws SQLException {
        List<JobSummary> summaries = store.summaries();
        assertEquals(1, summaries.size());
        return summaries.getFirst();
    }

    private void good(String server, String job, long size) throws SQLException {
        store.save(new BackupResult(server, job, "success", size, 12L, "a".repeat(64)));
    }

    private void failed(String server, String job) throws SQLException {
        store.save(new BackupResult(server, job, "failed", 0L, 3L, null));
    }
}
