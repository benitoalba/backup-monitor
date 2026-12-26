package io.github.benitoalba.backupmonitor;

import static io.github.benitoalba.backupmonitor.HttpApiTest.assertMetric;
import static io.github.benitoalba.backupmonitor.TestClient.failedBackup;
import static io.github.benitoalba.backupmonitor.TestClient.goodBackup;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Follows a report through the whole service: HTTP, PostgreSQL and /metrics. */
class BackupMonitorIT {

    private HttpServer server;
    private TestClient client;

    @BeforeEach
    void start() throws Exception {
        server = new HttpApi(TestDatabase.emptyStore(), TestClient.TOKEN).start(0);
        client = new TestClient(server);
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void aReportEndsUpInTheMetrics() throws Exception {
        assertEquals(200, client.get("/health").statusCode());
        for (long size : new long[] {1_000, 1_100, 1_200, 100}) {
            assertEquals(201, client.report(goodBackup("web-01", "files", size)).statusCode());
        }

        String metrics = client.get("/metrics").body();
        assertMetric(metrics, "backup_last_size_bytes", "web-01", "files", 100);
        assertMetric(metrics, "backup_usual_size_bytes", "web-01", "files", 1_100);
        assertMetric(metrics, "backup_last_report_success", "web-01", "files", 1);
    }

    @Test
    void aServerWhoseFirstBackupFailsIsVisible() throws Exception {
        assertEquals(201, client.report(failedBackup("web-02", "files")).statusCode());

        String metrics = client.get("/metrics").body();
        assertMetric(metrics, "backup_last_success_timestamp_seconds", "web-02", "files", 0);
        assertMetric(metrics, "backup_last_report_success", "web-02", "files", 0);
    }
}
