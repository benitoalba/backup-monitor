package io.github.benitoalba.backupmonitor;

import java.sql.SQLException;
import java.util.List;

/** Where backup results are kept. The unit tests use a version that lives in memory. */
public interface BackupStore {

    void save(BackupResult result) throws SQLException;

    /** One summary per server and job. */
    List<JobSummary> summaries() throws SQLException;

    /** Throws an exception if the database doesn't answer. */
    void check() throws SQLException;
}
