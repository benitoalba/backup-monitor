package io.github.benitoalba.backupmonitor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.time.Instant;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import org.junit.jupiter.api.Test;

class JsonLogFormatterTest {

    private final LogRecord log = new LogRecord(Level.WARNING, "Report rejected");

    @Test
    void writesTheBasicFields() {
        log.setInstant(Instant.parse("2026-01-02T03:04:05.678912Z"));
        JsonObject json = format();
        assertEquals("2026-01-02T03:04:05.678Z", json.get("@timestamp").getAsString());
        assertEquals("WARNING", json.get("log.level").getAsString());
        assertEquals("Report rejected", json.get("message").getAsString());
    }

    @Test
    void addsTheExtraFieldsWithTheirType() {
        log.setParameters(new Object[] {Map.of("backup.server", "web-01", "backup.size_bytes", 5_000L)});
        JsonObject json = format();
        assertEquals("web-01", json.get("backup.server").getAsString());
        assertTrue(json.getAsJsonPrimitive("backup.size_bytes").isNumber());
    }

    @Test
    void anErrorStaysInOneLine() {
        log.setThrown(new IllegalStateException("no\nconnection"));
        JsonObject json = format();
        assertEquals("no\nconnection", json.get("error.message").getAsString());
        assertTrue(json.get("error.stack_trace").getAsString().contains("JsonLogFormatterTest"));
    }

    /** Every message must be exactly one line, or Filebeat would read it as several. */
    private JsonObject format() {
        String text = new JsonLogFormatter().format(log);
        assertEquals(text.length() - 1, text.indexOf('\n'));
        return JsonParser.parseString(text).getAsJsonObject();
    }
}
