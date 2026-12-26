package io.github.benitoalba.backupmonitor;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the results in PostgreSQL, which the service uses, or in Oracle. Only the creation of the
 * table is different: the other statements are the same in both. It opens a connection for each operation: with a few reports a
 * day and a read every 15 seconds, a connection pool would add a dependency and gain nothing.
 */
public final class DatabaseBackupStore implements BackupStore {

    /** With fewer earlier backups than this, there is no "usual" size to compare with. */
    static final int MIN_EARLIER_BACKUPS = 3;

    private static final String INSERT = """
            INSERT INTO backup_result (server, job, status, size_bytes, duration_seconds, checksum)
            VALUES (?, ?, ?, ?, ?, ?)
            """;

    private final String url;
    private final String user;
    private final String password;

    public DatabaseBackupStore(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
        DriverManager.setLoginTimeout(5);
    }

    /** Safe to run at every start: it only creates what doesn't exist. */
    public void createTable() throws SQLException {
        String schema = url.startsWith("jdbc:oracle:") ? "/schema-oracle.sql" : "/schema-postgresql.sql";
        try (Connection connection = connect();
                Statement statement = connection.createStatement()) {
            // One by one, because Oracle doesn't accept several statements together.
            for (String sql : resource(schema).split(";")) {
                if (!sql.isBlank()) {
                    statement.execute(sql);
                }
            }
        }
    }

    @Override
    public void save(BackupResult result) throws SQLException {
        // The ? placeholders send the values apart from the SQL, which prevents SQL injection.
        try (Connection connection = connect();
                PreparedStatement insert = connection.prepareStatement(INSERT)) {
            insert.setString(1, result.server());
            insert.setString(2, result.job());
            insert.setString(3, result.status());
            insert.setLong(4, result.sizeBytes());
            insert.setLong(5, result.durationSeconds());
            insert.setString(6, result.checksum());
            insert.executeUpdate();
        }
    }

    @Override
    public List<JobSummary> summaries() throws SQLException {
        List<JobSummary> summaries = new ArrayList<>();
        try (Connection connection = connect();
                Statement statement = connection.createStatement();
                ResultSet row = statement.executeQuery(resource("/job-summary.sql"))) {
            while (row.next()) {
                boolean enoughHistory = row.getInt("earlier_successes") >= MIN_EARLIER_BACKUPS;
                summaries.add(new JobSummary(
                        row.getString("server"),
                        row.getString("job"),
                        instant(row, "last_success_at"),
                        instant(row, "last_failure_at"),
                        row.getObject("last_size_bytes", Long.class),
                        row.getObject("last_duration_seconds", Long.class),
                        enoughHistory ? row.getDouble("median_size_bytes") : null));
            }
        }
        return summaries;
    }

    @Override
    public void check() throws SQLException {
        try (Connection connection = connect();
                Statement statement = connection.createStatement()) {
            statement.execute("SELECT 1");
        }
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        OffsetDateTime value = row.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static String resource(String name) {
        try (InputStream file = DatabaseBackupStore.class.getResourceAsStream(name)) {
            return new String(file.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
