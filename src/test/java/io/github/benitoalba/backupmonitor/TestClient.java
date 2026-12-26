package io.github.benitoalba.backupmonitor;

import com.sun.net.httpserver.HttpServer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;

/** Sends real HTTP requests to a service started by a test. */
class TestClient {

    static final String TOKEN = "test-token-0123456789";

    private final HttpClient http = HttpClient.newHttpClient();
    private final String address;

    TestClient(HttpServer server) {
        this.address = "http://localhost:" + server.getAddress().getPort();
    }

    HttpResponse<String> get(String path) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(address + path)).build(), BodyHandlers.ofString());
    }

    HttpResponse<String> report(String json) throws Exception {
        return report(json, "Bearer " + TOKEN);
    }

    HttpResponse<String> report(String json, String authorization) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(address + "/api/backups"))
                .header("Content-Type", "application/json")
                .POST(BodyPublishers.ofString(json));
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        return http.send(request.build(), BodyHandlers.ofString());
    }

    static String goodBackup(String server, String job, long sizeBytes) {
        return """
                {"server": "%s", "job": "%s", "status": "success", "sizeBytes": %d,
                 "durationSeconds": 12, "checksum": "%s"}
                """.formatted(server, job, sizeBytes, "a".repeat(64));
    }

    static String failedBackup(String server, String job) {
        return """
                {"server": "%s", "job": "%s", "status": "failed", "sizeBytes": 0, "durationSeconds": 3}
                """.formatted(server, job);
    }
}
