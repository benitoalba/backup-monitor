package io.github.benitoalba.backupmonitor;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.Strictness;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.prometheus.metrics.exporter.httpserver.MetricsHandler;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

/** The web server: receives backup results and answers /health and /metrics. */
public final class HttpApi {

    static final int MAX_BODY_BYTES = 10_000;

    private static final Logger LOG = Logger.getLogger(HttpApi.class.getName());
    private static final Gson GSON = new GsonBuilder().setStrictness(Strictness.STRICT).create();

    private final BackupStore store;
    private final BackupMetrics metrics;
    private final byte[] expectedAuthorization;

    public HttpApi(BackupStore store, String token) {
        this.store = store;
        this.metrics = new BackupMetrics(store);
        this.expectedAuthorization = ("Bearer " + token).getBytes(StandardCharsets.UTF_8);
    }

    /** Port 0 means "any free port", which the tests use. */
    public HttpServer start(int port) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/api/backups", this::receiveBackup);
        server.createContext("/health", this::health);
        server.createContext("/metrics", new MetricsHandler(metrics.registry()));
        server.start();
        return server;
    }

    private void receiveBackup(HttpExchange exchange) throws IOException {
        if (!exchange.getRequestURI().getPath().equals("/api/backups")) {
            reply(exchange, 404, Map.of("errors", List.of("not found")));
            return;
        }
        if (!exchange.getRequestMethod().equals("POST")) {
            exchange.getResponseHeaders().set("Allow", "POST");
            reply(exchange, 405, Map.of("errors", List.of("use POST")));
            return;
        }
        if (!isAuthorized(exchange)) {
            metrics.countReport("unauthorized");
            logRejection(exchange, "missing or wrong token");
            exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer");
            reply(exchange, 401, Map.of("errors", List.of("missing or wrong token")));
            return;
        }

        byte[] body = exchange.getRequestBody().readNBytes(MAX_BODY_BYTES + 1);
        if (body.length > MAX_BODY_BYTES) {
            reject(exchange, 413, List.of("the report is larger than " + MAX_BODY_BYTES + " bytes"));
            return;
        }

        BackupResult result;
        try {
            result = GSON.fromJson(new String(body, StandardCharsets.UTF_8), BackupResult.class);
        } catch (JsonParseException e) {
            reject(exchange, 400, List.of("the body is not valid JSON for a backup report"));
            return;
        }
        List<String> problems = result == null ? List.of("the body is empty") : result.problems();
        if (!problems.isEmpty()) {
            reject(exchange, 400, problems);
            return;
        }

        try {
            store.save(result);
        } catch (SQLException e) {
            metrics.countReport("error");
            LOG.log(Level.SEVERE, "Could not save the report", e);
            // 503 tells the sender that the report was fine and it can try again.
            reply(exchange, 503, Map.of("errors", List.of("the database is not available, try again")));
            return;
        }
        metrics.countReport("stored");
        LOG.log(Level.INFO, "Report stored", Map.of(
                "backup.server", result.server(),
                "backup.job", result.job(),
                "backup.status", result.status(),
                "backup.size_bytes", result.sizeBytes(),
                "backup.duration_seconds", result.durationSeconds()));
        reply(exchange, 201, Map.of("result", "stored"));
    }

    private void health(HttpExchange exchange) throws IOException {
        try {
            store.check();
            reply(exchange, 200, Map.of("status", "ok"));
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "Health check failed: " + e.getMessage());
            reply(exchange, 503, Map.of("status", "database not available"));
        }
    }

    /** Compares in constant time, so response times give no clues about the token. */
    private boolean isAuthorized(HttpExchange exchange) {
        String header = exchange.getRequestHeaders().getFirst("Authorization");
        return header != null
                && MessageDigest.isEqual(header.getBytes(StandardCharsets.UTF_8), expectedAuthorization);
    }

    private void reject(HttpExchange exchange, int status, List<String> problems) throws IOException {
        metrics.countReport("invalid");
        logRejection(exchange, String.join("; ", problems));
        reply(exchange, status, Map.of("errors", problems));
    }

    private static void logRejection(HttpExchange exchange, String reason) {
        LOG.log(Level.WARNING, "Report rejected", Map.of(
                "event.reason", reason,
                "client.ip", exchange.getRemoteAddress().getAddress().getHostAddress()));
    }

    private static void reply(HttpExchange exchange, int status, Object body) throws IOException {
        byte[] json = GSON.toJson(body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, json.length);
        exchange.getResponseBody().write(json);
        exchange.close();
    }
}
