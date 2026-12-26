package io.github.benitoalba.backupmonitor;

import java.util.Map;

/** Settings read from environment variables. The service doesn't start if one is missing. */
public record Settings(int port, String dbUrl, String dbUser, String dbPassword, String token) {

    static final int MIN_TOKEN_LENGTH = 16;

    public static Settings from(Map<String, String> env) {
        String token = required(env, "BACKUP_TOKEN");
        if (token.length() < MIN_TOKEN_LENGTH) {
            throw new IllegalArgumentException(
                    "BACKUP_TOKEN must have at least " + MIN_TOKEN_LENGTH + " characters");
        }
        return new Settings(
                Integer.parseInt(env.getOrDefault("PORT", "8080")),
                required(env, "DB_URL"),
                required(env, "DB_USER"),
                required(env, "DB_PASSWORD"),
                token);
    }

    private static String required(Map<String, String> env, String name) {
        String value = env.get(name);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Environment variable " + name + " is missing");
        }
        return value;
    }

    /** A record prints all its fields by default. This keeps the password and token out of logs. */
    @Override
    public String toString() {
        return "Settings[port=" + port + ", dbUrl=" + dbUrl + ", dbUser=" + dbUser + "]";
    }
}
