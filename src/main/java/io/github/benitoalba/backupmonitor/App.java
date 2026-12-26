package io.github.benitoalba.backupmonitor;

import com.sun.net.httpserver.HttpServer;
import java.util.logging.Logger;

/** Starts the service: read the settings, prepare the database, open the port. */
public final class App {

    public static void main(String[] args) throws Exception {
        // One line per message: date, level, text and, if there is one, the error.
        System.setProperty("java.util.logging.SimpleFormatter.format",
                "%1$tFT%1$tT%1$tz %4$s %5$s%6$s%n");

        Settings settings = Settings.from(System.getenv());
        PostgresBackupStore store =
                new PostgresBackupStore(settings.dbUrl(), settings.dbUser(), settings.dbPassword());
        store.createTable();

        HttpServer server = new HttpApi(store, settings.token()).start(settings.port());
        // On "docker stop", give the requests in progress up to 2 seconds to finish.
        Runtime.getRuntime().addShutdownHook(new Thread(() -> server.stop(2)));
        Logger.getLogger(App.class.getName()).info("Started with " + settings);
    }

    private App() {}
}
