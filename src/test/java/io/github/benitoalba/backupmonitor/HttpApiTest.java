package io.github.benitoalba.backupmonitor;

import static io.github.benitoalba.backupmonitor.TestClient.goodBackup;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class HttpApiTest {

    private final FakeBackupStore store = new FakeBackupStore();
    private HttpServer server;
    private TestClient client;

    @BeforeEach
    void start() throws Exception {
        server = new HttpApi(store, TestClient.TOKEN).start(0);
        client = new TestClient(server);
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void storesAValidReport() throws Exception {
        assertEquals(201, client.report(goodBackup("web-01", "files", 1_000)).statusCode());
        var expected = new BackupResult("web-01", "files", "success", 1_000L, 12L, "a".repeat(64));
        assertEquals(List.of(expected), store.saved);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"Bearer wrong-token-0123456", "Bearer ", "test-token-0123456789", "Basic dGVzdA=="})
    void rejectsAMissingOrWrongToken(String authorization) throws Exception {
        assertEquals(401, client.report(goodBackup("web-01", "files", 1_000), authorization).statusCode());
        assertTrue(store.saved.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "hello", "[]", "{\"server\": \"web-01\"", "{\"sizeBytes\": \"big\"}"})
    void rejectsABodyThatIsNotAReport(String body) throws Exception {
        assertEquals(400, client.report(body).statusCode());
        assertTrue(store.saved.isEmpty());
    }

    @Test
    void explainsWhatIsWrong() throws Exception {
        var response = client.report(goodBackup("web 01", "files", -5));
        assertEquals(400, response.statusCode());
        assertTrue(response.body().contains("server must have"));
        assertTrue(response.body().contains("sizeBytes must be"));
    }

    @Test
    void rejectsAHugeBody() throws Exception {
        assertEquals(413, client.report(" ".repeat(HttpApi.MAX_BODY_BYTES + 1)).statusCode());
    }

    @Test
    void onlyAcceptsPostOnTheExactPath() throws Exception {
        assertEquals(405, client.get("/api/backups").statusCode());
        assertEquals(404, client.get("/api/backups/1").statusCode());
        assertEquals(404, client.get("/").statusCode());
    }

    @Test
    void asksToTryAgainWhenTheDatabaseIsDown() throws Exception {
        store.down = true;
        assertEquals(503, client.report(goodBackup("web-01", "files", 1_000)).statusCode());
    }

    @Test
    void healthFollowsTheDatabase() throws Exception {
        assertEquals(200, client.get("/health").statusCode());
        store.down = true;
        assertEquals(503, client.get("/health").statusCode());
    }

    @Test
    void publishesTheStateOfEachJob() throws Exception {
        Instant success = Instant.ofEpochSecond(1_700_000_000);
        store.summaries = List.of(
                new JobSummary("web-01", "files", success, null, 900L, 12L, 1_000.0),
                new JobSummary("db-01", "postgres", success, success.plusSeconds(60), 500L, 8L, null),
                new JobSummary("new-01", "files", null, success, null, null, null));

        String metrics = client.get("/metrics").body();

        assertMetric(metrics, "backup_last_success_timestamp_seconds", "web-01", "files", 1.7E9);
        assertMetric(metrics, "backup_last_size_bytes", "web-01", "files", 900);
        assertMetric(metrics, "backup_usual_size_bytes", "web-01", "files", 1_000);
        assertMetric(metrics, "backup_last_duration_seconds", "web-01", "files", 12);
        assertMetric(metrics, "backup_last_report_success", "web-01", "files", 1);
        // The last report of db-01 was a failure, and there is too little history for a usual size.
        assertMetric(metrics, "backup_last_report_success", "db-01", "postgres", 0);
        assertFalse(metrics.contains("backup_usual_size_bytes{backup_job=\"postgres\""));
        // new-01 has never had a good backup: 0 makes the "missing backup" alert fire.
        assertMetric(metrics, "backup_last_success_timestamp_seconds", "new-01", "files", 0);
    }

    @Test
    void countsReportsByResult() throws Exception {
        client.report(goodBackup("web-01", "files", 1_000));
        client.report("not json");
        client.report(goodBackup("web-01", "files", 1_000), "Bearer wrong");

        String metrics = client.get("/metrics").body();
        for (String result : List.of("stored", "invalid", "unauthorized")) {
            assertTrue(metrics.contains("backup_reports_total{result=\"" + result + "\"} 1.0"), metrics);
        }
        assertTrue(metrics.contains("backup_reports_total{result=\"error\"} 0.0"), metrics);
    }

    @Test
    void metricsFailInsteadOfShowingOldNumbers() throws Exception {
        store.down = true;
        assertEquals(500, client.get("/metrics").statusCode());
    }

    static void assertMetric(String metrics, String name, String server, String job, double value) {
        String line = "%s{backup_job=\"%s\",server=\"%s\"} %s".formatted(name, job, server, value);
        assertTrue(metrics.contains(line), "Expected " + line + " in:\n" + metrics);
    }
}
