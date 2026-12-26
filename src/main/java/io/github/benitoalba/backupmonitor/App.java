package io.github.benitoalba.backupmonitor;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.util.logging.FileHandler;
import java.util.logging.Handler;
import java.util.logging.Logger;

/** Starts the service: read the settings, prepare the database, open the port. */
public final class App {

    public static void main(String[] args) throws Exception {
        setUpLogs(System.getenv("LOG_FILE"));

        Settings settings = Settings.from(System.getenv());
        DatabaseBackupStore store =
                new DatabaseBackupStore(settings.dbUrl(), settings.dbUser(), settings.dbPassword());
        store.createTable();

        HttpServer server = new HttpApi(store, settings.token()).start(settings.port());
        // On "docker stop", give the requests in progress up to 2 seconds to finish.
        Runtime.getRuntime().addShutdownHook(new Thread(() -> server.stop(2)));
        Logger.getLogger(App.class.getName()).info("Started with " + settings);
    }

    /** Logs always go to the console, and also to a file if there is one for Filebeat to read. */
    private static void setUpLogs(String file) throws IOException {
        Logger root = Logger.getLogger("");
        if (file != null) {
            // Up to 3 files of 10 MB. When the last one is full, the oldest is deleted.
            root.addHandler(new FileHandler(file, 10_000_000, 3, true));
        }
        for (Handler handler : root.getHandlers()) {
            handler.setFormatter(new JsonLogFormatter());
        }
    }

    private App() {}
}
