package com.fis.OS.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * Single source of "now" for persisted timestamps and business dates (SD-epic-3 §21).
 *
 * <p>Storage rule: every {@code TIMESTAMP} column holds UTC wall time, independent of the JVM
 * default zone. Business calendar dates (contract sign date, number years, overdue flag) are taken
 * in {@link #BUSINESS_ZONE}. API responses expose instants via {@link #toInstant(LocalDateTime)}.
 *
 * @author Claude Code
 */
public final class AppTime {

    public static final ZoneOffset UTC = ZoneOffset.UTC;
    public static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private AppTime() {
    }

    /** Current UTC wall time from the system clock; for entity lifecycle callbacks. */
    public static LocalDateTime nowUtc() {
        return LocalDateTime.now(UTC);
    }

    /** Current UTC wall time from the given clock (whatever its zone). */
    public static LocalDateTime nowUtc(Clock clock) {
        return LocalDateTime.ofInstant(clock.instant(), UTC);
    }

    /** Today's calendar date in Vietnam business time, from the given clock (whatever its zone). */
    public static LocalDate businessToday(Clock clock) {
        return LocalDate.ofInstant(clock.instant(), BUSINESS_ZONE);
    }

    /** Converts an epoch instant to the stored UTC wall time; null-safe. */
    public static LocalDateTime fromInstant(Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, UTC);
    }

    /** Converts a stored UTC wall time to an instant for API output; null-safe. */
    public static Instant toInstant(LocalDateTime utcWallTime) {
        return utcWallTime == null ? null : utcWallTime.toInstant(UTC);
    }
}
