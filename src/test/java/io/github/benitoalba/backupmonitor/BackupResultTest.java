package io.github.benitoalba.backupmonitor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class BackupResultTest {

    private static final String CHECKSUM = "a".repeat(64);

    @Test
    void acceptsAGoodBackup() {
        var result = new BackupResult("web-01", "files", "success", 1_000L, 12L, CHECKSUM);
        assertEquals(List.of(), result.problems());
    }

    @Test
    void acceptsAFailedBackupWithoutChecksum() {
        var result = new BackupResult("web-01", "files", "failed", 0L, 3L, null);
        assertEquals(List.of(), result.problems());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "-web", "web 01", "web\n01", "web\"01", "../etc"})
    void rejectsABadServerName(String server) {
        var result = new BackupResult(server, "files", "success", 1_000L, 12L, CHECKSUM);
        assertEquals(1, result.problems().size());
        assertTrue(result.problems().getFirst().startsWith("server"));
    }

    @Test
    void rejectsANameThatIsTooLong() {
        var result = new BackupResult("web-01", "j".repeat(65), "success", 1_000L, 12L, CHECKSUM);
        assertTrue(result.problems().getFirst().startsWith("job"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "SUCCESS", "ok"})
    void rejectsAnUnknownStatus(String status) {
        var result = new BackupResult("web-01", "files", status, 1_000L, 12L, CHECKSUM);
        assertTrue(result.problems().contains("status must be success or failed"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "abc", "ZZZZ"})
    void aGoodBackupNeedsAChecksum(String checksum) {
        var result = new BackupResult("web-01", "files", "success", 1_000L, 12L, checksum);
        assertTrue(result.problems().getFirst().startsWith("checksum"));
    }

    @Test
    void reportsEveryProblemAtOnce() {
        var result = new BackupResult(null, null, null, null, -1L, null);
        assertEquals(5, result.problems().size());
    }
}
