package com.orivo.OS.support;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.TimeZone;

/**
 * Temporarily switches the JVM default zone, so tests can prove that stored timestamps are UTC even on
 * a non-UTC JVM. Use in try-with-resources.
 *
 * @author Claude Code
 */
public final class JvmZone implements AutoCloseable {

    private final TimeZone previous = TimeZone.getDefault();

    private JvmZone(String zone) {
        TimeZone.setDefault(TimeZone.getTimeZone(zone));
    }

    /** @return a scope in which the JVM default zone is Asia/Ho_Chi_Minh (UTC+7) */
    public static JvmZone vietnam() {
        return new JvmZone("Asia/Ho_Chi_Minh");
    }

    /** @return the current UTC wall time */
    public static LocalDateTime utcNow() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }

    @Override
    public void close() {
        TimeZone.setDefault(previous);
    }
}
