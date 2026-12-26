package io.github.benitoalba.backupmonitor;

import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * The empty PostgreSQL or Oracle database that the integration tests use. They fail, instead of being
 * skipped, if it isn't configured: a skipped test looks too much like a passed one.
 */
class TestDatabase {

    static final String URL = variable("TEST_DB_URL");
    static final String USER = variable("TEST_DB_USER");
    static final String PASSWORD = variable("TEST_DB_PASSWORD");

    static DatabaseBackupStore emptyStore() throws SQLException {
        DatabaseBackupStore store = new DatabaseBackupStore(URL, USER, PASSWORD);
        store.createTable();
        execute("DELETE FROM backup_result");
        return store;
    }

    static void execute(String sql) throws SQLException {
        try (var connection = DriverManager.getConnection(URL, USER, PASSWORD);
                var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static String variable(String name) {
        String value = System.getenv(name);
        if (value == null) {
            throw new IllegalStateException("The integration tests need the variable " + name);
        }
        return value;
    }
}
