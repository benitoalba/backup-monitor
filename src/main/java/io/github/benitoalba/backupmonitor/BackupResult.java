package io.github.benitoalba.backupmonitor;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * What a server reports after each backup. The numbers are objects (Long, not long) so that a
 * missing field arrives as null and can be reported, instead of silently becoming 0.
 */
public record BackupResult(
        String server, String job, String status, Long sizeBytes, Long durationSeconds, String checksum) {

    public static final String SUCCESS = "success";
    public static final String FAILED = "failed";

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,63}");
    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");

    /** Returns every problem found, so the sender can fix them all at once. Empty means valid. */
    public List<String> problems() {
        List<String> problems = new ArrayList<>();
        if (server == null || !NAME.matcher(server).matches()) {
            problems.add("server must have 1 to 64 letters, digits, dots, hyphens or underscores");
        }
        if (job == null || !NAME.matcher(job).matches()) {
            problems.add("job must have 1 to 64 letters, digits, dots, hyphens or underscores");
        }
        if (!SUCCESS.equals(status) && !FAILED.equals(status)) {
            problems.add("status must be success or failed");
        }
        if (sizeBytes == null || sizeBytes < 0) {
            problems.add("sizeBytes must be 0 or more");
        }
        if (durationSeconds == null || durationSeconds < 0) {
            problems.add("durationSeconds must be 0 or more");
        }
        // A failed backup may have no file, so only a good one needs a checksum.
        boolean checksumNeeded = SUCCESS.equals(status) || checksum != null;
        if (checksumNeeded && (checksum == null || !SHA256.matcher(checksum).matches())) {
            problems.add("checksum must be a SHA-256 value: 64 lowercase hexadecimal digits");
        }
        return problems;
    }
}
