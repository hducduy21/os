package com.orivo.OS.service;

import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.RateLimitedException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests of {@link RequestRateLimiter} (US-103, US-107).
 *
 * @author Claude Code
 */
class RequestRateLimiterTest {

    private static final Duration WINDOW = Duration.ofMinutes(1);

    private Instant now = Instant.parse("2026-12-22T03:00:00Z");
    private final RequestRateLimiter limiter = new RequestRateLimiter(new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    });

    @Test
    void sixtyFirstRequest_isRejectedWithTheRemainingSecondsRoundedUp() {
        IntStream.range(0, 60).forEach(i -> limiter.acquire("view", "ip", 60, WINDOW));
        now = now.plusMillis(500);

        assertThatThrownBy(() -> limiter.acquire("view", "ip", 60, WINDOW))
                .isInstanceOfSatisfying(RateLimitedException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
                    assertThat(e.getRetryAfterSeconds()).isEqualTo(60);
                });
    }

    @Test
    void windowEnd_resetsTheCounter_andRejectionsDoNotExtendIt() {
        limiter.acquire("view", "ip", 1, WINDOW);
        now = now.plusSeconds(59);
        assertThatThrownBy(() -> limiter.acquire("view", "ip", 1, WINDOW)).isInstanceOf(RateLimitedException.class);
        now = now.plusSeconds(1);

        limiter.acquire("view", "ip", 1, WINDOW);
    }

    @Test
    void requireAvailable_neverCounts_andRefusesOnlyAFullOpenWindow() {
        for (int i = 0; i < 5; i++) {
            limiter.requireAvailable("view", "ip", 1);
        }
        limiter.acquire("view", "ip", 1, WINDOW);

        assertThatThrownBy(() -> limiter.requireAvailable("view", "ip", 1)).isInstanceOf(RateLimitedException.class);
        now = now.plus(WINDOW);
        limiter.requireAvailable("view", "ip", 1);
    }

    @Test
    void bucketsAndKeys_areCountedSeparately() {
        limiter.acquire("view", "a", 1, WINDOW);
        limiter.acquire("view", "b", 1, WINDOW);
        limiter.acquire("submit", "a", 1, WINDOW);

        assertThat(limiter.size()).isEqualTo(3);
    }

    @Test
    void parallelBurst_neverPassesMoreThanMax() {
        AtomicInteger passed = new AtomicInteger();
        List<CompletableFuture<Void>> calls = IntStream.range(0, 500)
                .mapToObj(i -> CompletableFuture.runAsync(() -> {
                    try {
                        limiter.acquire("view", "ip", 50, WINDOW);
                        passed.incrementAndGet();
                    } catch (RateLimitedException ignored) {
                        // expected for the rest
                    }
                })).toList();
        calls.forEach(CompletableFuture::join);

        assertThat(passed).hasValue(50);
    }

    @Test
    void evictExpired_dropsOnlyFinishedWindows() {
        limiter.acquire("view", "old", 1, WINDOW);
        limiter.acquire("submit", "long", 1, Duration.ofHours(1));
        now = now.plus(WINDOW);

        limiter.evictExpired();

        assertThat(limiter.size()).isEqualTo(1);
    }

    @Test
    void keyCap_evictsTheWindowsEndingFirst() {
        limiter.acquire("view", "first", 1, Duration.ofSeconds(10));
        IntStream.range(1, RequestRateLimiter.MAX_KEYS)
                .forEach(i -> limiter.acquire("view", "k" + i, 1, WINDOW));

        limiter.acquire("view", "new", 1, WINDOW);

        assertThat(limiter.size()).isLessThan(RequestRateLimiter.MAX_KEYS);
        // the window ending first was evicted, so its key starts again
        limiter.acquire("view", "first", 1, WINDOW);
    }
}
