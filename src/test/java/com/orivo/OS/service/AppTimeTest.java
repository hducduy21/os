package com.orivo.OS.service;

import com.orivo.OS.support.JvmZone;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link AppTime} (SD-epic-3 §21).
 *
 * @author Claude Code
 */
class AppTimeTest {

    @Test
    void nowUtc_systemClock_ignoresJvmDefaultZone() {
        try (JvmZone zone = JvmZone.vietnam()) {
            LocalDateTime before = JvmZone.utcNow().truncatedTo(ChronoUnit.MICROS);

            assertThat(AppTime.nowUtc()).isBetween(before, JvmZone.utcNow());
        }
    }

    @ParameterizedTest
    @CsvSource({"Z", "Asia/Ho_Chi_Minh", "America/New_York"})
    void nowUtc_injectedClock_ignoresClockZone(String zone) {
        Clock clock = Clock.fixed(Instant.parse("2026-12-31T17:30:00Z"), ZoneId.of(zone));

        assertThat(AppTime.nowUtc(clock)).isEqualTo(LocalDateTime.of(2026, 12, 31, 17, 30));
    }

    @ParameterizedTest
    @CsvSource({"Z", "Asia/Ho_Chi_Minh"})
    void nowUtc_injectedClock_truncatesToMicroseconds(String zone) {
        // BUG-083: Postgres TIMESTAMP keeps microseconds; the value returned must equal the one read back
        Clock clock = Clock.fixed(Instant.parse("2026-12-16T02:34:46.368336680Z"), ZoneId.of(zone));

        assertThat(AppTime.nowUtc(clock)).isEqualTo(LocalDateTime.of(2026, 12, 16, 2, 34, 46, 368_336_000));
        assertThat(AppTime.toInstant(AppTime.nowUtc(clock))).isEqualTo(Instant.parse("2026-12-16T02:34:46.368336Z"));
    }

    @Test
    void nowUtc_systemClock_hasNoSubMicrosecondPart() {
        assertThat(AppTime.nowUtc().getNano() % 1_000).isZero();
    }

    @ParameterizedTest
    @CsvSource({
            "2026-12-31T16:59:59Z, 2026-12-31",
            "2026-12-31T17:00:00Z, 2027-01-01",
            "2026-12-31T17:30:00Z, 2027-01-01",
            "2026-12-13T02:00:00Z, 2026-12-13"
    })
    void businessToday_isVietnamDate(String instant, LocalDate expected) {
        assertThat(AppTime.businessToday(Clock.fixed(Instant.parse(instant), ZoneOffset.UTC))).isEqualTo(expected);
    }

    @Test
    void toInstant_readsValueAsUtcOnAnyJvmZone() {
        try (JvmZone zone = JvmZone.vietnam()) {
            assertThat(AppTime.toInstant(LocalDateTime.of(2026, 12, 13, 5, 4, 3, 123_456_000)))
                    .isEqualTo(Instant.parse("2026-12-13T05:04:03.123456Z"));
        }
    }

    @Test
    void fromInstant_returnsUtcWallTimeOnAnyJvmZone() {
        try (JvmZone zone = JvmZone.vietnam()) {
            assertThat(AppTime.fromInstant(Instant.parse("2026-12-13T05:04:03Z")))
                    .isEqualTo(LocalDateTime.of(2026, 12, 13, 5, 4, 3));
        }
    }

    @Test
    void conversions_null_returnNull() {
        assertThat(AppTime.toInstant(null)).isNull();
        assertThat(AppTime.fromInstant(null)).isNull();
    }
}
