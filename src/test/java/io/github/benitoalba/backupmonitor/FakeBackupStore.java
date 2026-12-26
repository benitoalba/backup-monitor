package io.github.benitoalba.backupmonitor;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Keeps everything in memory, so the HTTP tests need no database. It can also pretend to be down. */
class FakeBackupStore implements BackupStore {

    final List<BackupResult> saved = new ArrayList<>();
    List<JobSummary> summaries = List.of();
    boolean down;

    @Override
    public void save(BackupResult result) throws SQLException {
        check();
        saved.add(result);
    }

    @Override
    public List<JobSummary> summaries() throws SQLException {
        check();
        return summaries;
    }

    @Override
    public void check() throws SQLException {
        if (down) {
            throw new SQLException("connection refused");
        }
    }
}
