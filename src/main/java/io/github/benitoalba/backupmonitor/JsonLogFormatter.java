package io.github.benitoalba.backupmonitor;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Formatter;
import java.util.logging.LogRecord;

/**
 * Writes each log message as one line of JSON, so that Elasticsearch can search by field instead
 * of by text. The extra fields go in a Map: {@code LOG.log(Level.INFO, "message", Map.of(...))}.
 */
public final class JsonLogFormatter extends Formatter {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);

    @Override
    public String format(LogRecord log) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("@timestamp", TIME.format(log.getInstant()));
        line.put("log.level", log.getLevel().getName());
        line.put("service.name", "backup-monitor");
        line.put("message", log.getMessage());

        Object[] parameters = log.getParameters();
        if (parameters != null && parameters.length > 0 && parameters[0] instanceof Map<?, ?> fields) {
            fields.forEach((name, value) -> line.put(name.toString(), value));
        }
        if (log.getThrown() != null) {
            StringWriter trace = new StringWriter();
            log.getThrown().printStackTrace(new PrintWriter(trace));
            line.put("error.message", String.valueOf(log.getThrown().getMessage()));
            line.put("error.stack_trace", trace.toString());
        }
        return GSON.toJson(line) + "\n";
    }
}
