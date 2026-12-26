package io.github.benitoalba.backupmonitor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SettingsTest {

    private final Map<String, String> env = new HashMap<>(Map.of(
            "DB_URL", "jdbc:postgresql://db/backups",
            "DB_USER", "backups",
            "DB_PASSWORD", "test-password",
            "BACKUP_TOKEN", "test-token-0123456789"));

    @Test
    void usesPort8080ByDefault() {
        assertEquals(8080, Settings.from(env).port());
    }

    @Test
    void readsThePort() {
        env.put("PORT", "9000");
        assertEquals(9000, Settings.from(env).port());
    }

    @Test
    void saysWhichVariableIsMissing() {
        env.remove("DB_PASSWORD");
        var error = assertThrows(IllegalArgumentException.class, () -> Settings.from(env));
        assertTrue(error.getMessage().contains("DB_PASSWORD"));
    }

    @Test
    void refusesAShortToken() {
        env.put("BACKUP_TOKEN", "short");
        assertThrows(IllegalArgumentException.class, () -> Settings.from(env));
    }

    @Test
    void doesNotPrintSecrets() {
        String printed = Settings.from(env).toString();
        assertFalse(printed.contains("test-password"));
        assertFalse(printed.contains("test-token"));
    }
}
