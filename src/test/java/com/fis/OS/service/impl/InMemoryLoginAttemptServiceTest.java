package com.fis.OS.service.impl;

import com.fis.OS.config.LoginThrottleProperties;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.exception.RateLimitedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link InMemoryLoginAttemptService} (US-7) with a controllable clock.
 *
 * @author Claude Code
 */
class InMemoryLoginAttemptServiceTest {

    private static final String IP = "10.0.0.1";

    private MutableClock clock;
    private LoginThrottleProperties props;
    private InMemoryLoginAttemptService service;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-07T10:00:00Z"));
        props = new LoginThrottleProperties();
        props.setMaxFailuresPerEmail(5);
        props.setMaxFailuresPerIp(20);
        props.setWindow(Duration.ofMinutes(15));
        props.setMaxKeys(100);
        service = new InMemoryLoginAttemptService(props, clock);
    }

    @Test
    void checkAllowed_noFailures_passes() {
        assertThatCode(() -> service.checkAllowed("a@x.com", IP)).doesNotThrowAnyException();
    }

    @Test
    void checkAllowed_belowMaxFailures_passes() {
        fail("a@x.com", IP, 4);

        assertThatCode(() -> service.checkAllowed("a@x.com", IP)).doesNotThrowAnyException();
    }

    @Test
    void checkAllowed_atMaxEmailFailures_throwsRateLimitedWithWindowRemainder() {
        fail("a@x.com", IP, 5);
        clock.advance(Duration.ofMinutes(5));

        assertThatThrownBy(() -> service.checkAllowed("a@x.com", IP))
                .isInstanceOfSatisfying(RateLimitedException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_LOGIN_ATTEMPTS);
                    assertThat(e.getRetryAfterSeconds()).isEqualTo(600);
                });
    }

    @Test
    void checkAllowed_retryAfterRoundsUp() {
        fail("a@x.com", IP, 5);
        clock.advance(Duration.ofMinutes(15).minusMillis(1500));

        assertThatThrownBy(() -> service.checkAllowed("a@x.com", IP))
                .isInstanceOfSatisfying(RateLimitedException.class,
                        e -> assertThat(e.getRetryAfterSeconds()).isEqualTo(2));
    }

    @Test
    void checkAllowed_oneMillisBeforeWindowEnd_stillLockedMinOneSecond() {
        fail("a@x.com", IP, 5);
        clock.advance(Duration.ofMinutes(15).minusMillis(1));

        assertThatThrownBy(() -> service.checkAllowed("a@x.com", IP))
                .isInstanceOfSatisfying(RateLimitedException.class,
                        e -> assertThat(e.getRetryAfterSeconds()).isEqualTo(1));
    }

    @Test
    void checkAllowed_exactlyAtWindowEnd_unlocksAndEvictsLazily() {
        fail("a@x.com", IP, 5);
        clock.advance(Duration.ofMinutes(15));

        assertThatCode(() -> service.checkAllowed("a@x.com", IP)).doesNotThrowAnyException();
        // both expired windows are removed lazily on access
        assertThat(service.size()).isZero();
    }

    @Test
    void checkAllowed_emailIsTrimmedAndCaseInsensitive() {
        service.recordFailure("  Alice@X.com ", null);
        service.recordFailure("alice@x.COM", null);
        service.recordFailure("ALICE@x.com", null);
        service.recordFailure("alice@x.com ", null);
        service.recordFailure(" alice@x.com", null);

        assertThatThrownBy(() -> service.checkAllowed("alice@x.com", null))
                .isInstanceOf(RateLimitedException.class);
        assertThat(service.size()).isEqualTo(1);
    }

    @Test
    void checkAllowed_otherEmailAndOtherIpUnaffected() {
        fail("a@x.com", IP, 5);

        assertThatCode(() -> service.checkAllowed("b@x.com", "10.0.0.2")).doesNotThrowAnyException();
    }

    @Test
    void checkAllowed_lockedEmailFromOtherIp_stillThrows() {
        fail("a@x.com", IP, 5);

        assertThatThrownBy(() -> service.checkAllowed("a@x.com", "10.0.0.2"))
                .isInstanceOf(RateLimitedException.class);
    }

    @Test
    void checkAllowed_ipReachesMaxAcrossEmails_locksAnyEmail() {
        for (int i = 0; i < 20; i++) {
            service.recordFailure("user" + i + "@x.com", IP);
        }

        assertThatThrownBy(() -> service.checkAllowed("fresh@x.com", IP))
                .isInstanceOf(RateLimitedException.class);
        assertThatCode(() -> service.checkAllowed("fresh@x.com", "10.0.0.2")).doesNotThrowAnyException();
    }

    @Test
    void checkAllowed_ipOneBelowMax_passes() {
        for (int i = 0; i < 19; i++) {
            service.recordFailure("user" + i + "@x.com", IP);
        }

        assertThatCode(() -> service.checkAllowed("fresh@x.com", IP)).doesNotThrowAnyException();
    }

    @Test
    void checkAllowed_nullIp_onlyEmailChecked() {
        fail("a@x.com", null, 4);

        assertThatCode(() -> service.checkAllowed("a@x.com", null)).doesNotThrowAnyException();
        assertThat(service.size()).isEqualTo(1);
    }

    @Test
    void recordFailure_windowIsFixedFromFirstFailure() {
        service.recordFailure("a@x.com", IP);
        clock.advance(Duration.ofMinutes(14));
        fail("a@x.com", IP, 4); // 5th failure at minute 14 does not extend the window
        clock.advance(Duration.ofMinutes(1));

        assertThatCode(() -> service.checkAllowed("a@x.com", IP)).doesNotThrowAnyException();
    }

    @Test
    void recordFailure_afterWindowExpiry_startsNewWindowAtOne() {
        fail("a@x.com", IP, 4);
        clock.advance(Duration.ofMinutes(15));
        service.recordFailure("a@x.com", IP);
        fail("a@x.com", IP, 3);

        assertThatCode(() -> service.checkAllowed("a@x.com", IP)).doesNotThrowAnyException();
    }

    @Test
    void reset_clearsEmailCounterOnly() {
        for (int i = 0; i < 19; i++) {
            service.recordFailure("u" + i + "@x.com", IP);
        }
        fail("a@x.com", IP, 4); // ip now 23 -> locked
        assertThatThrownBy(() -> service.checkAllowed("a@x.com", IP)).isInstanceOf(RateLimitedException.class);

        service.reset("  A@x.com ");

        // email counter gone, ip counter still locked
        assertThatThrownBy(() -> service.checkAllowed("a@x.com", IP)).isInstanceOf(RateLimitedException.class);
        assertThatCode(() -> service.checkAllowed("a@x.com", "10.0.0.9")).doesNotThrowAnyException();
    }

    @Test
    void reset_afterEmailLock_unlocksEmail() {
        fail("a@x.com", IP, 5);

        service.reset("a@x.com");

        assertThatCode(() -> service.checkAllowed("a@x.com", IP)).doesNotThrowAnyException();
    }

    @Test
    void reset_unknownEmail_isNoop() {
        assertThatCode(() -> service.reset("nobody@x.com")).doesNotThrowAnyException();
        assertThat(service.size()).isZero();
    }

    @Test
    void evictExpired_removesOnlyExpiredWindows() {
        service.recordFailure("old@x.com", "1.1.1.1");
        clock.advance(Duration.ofMinutes(10));
        service.recordFailure("new@x.com", "2.2.2.2");
        clock.advance(Duration.ofMinutes(5)); // old windows exactly expired, new ones 5 min old

        service.evictExpired();

        assertThat(service.size()).isEqualTo(2); // email:new + ip:2.2.2.2
    }

    @Test
    void evictExpired_nothingExpired_keepsAll() {
        service.recordFailure("a@x.com", IP);

        service.evictExpired();

        assertThat(service.size()).isEqualTo(2);
    }

    @Test
    void recordFailure_atMaxKeysWithExpired_sweepsExpiredFirstAndKeepsFresh() {
        props.setMaxKeys(10);
        for (int i = 0; i < 10; i++) {
            service.recordFailure("old" + i + "@x.com", null);
        }
        clock.advance(Duration.ofMinutes(15));

        service.recordFailure("new@x.com", null);

        assertThat(service.size()).isEqualTo(1);
    }

    @Test
    void recordFailure_atMaxKeysAllFresh_evictsOldestDownToNinetyPercent() {
        props.setMaxKeys(10);
        for (int i = 0; i < 10; i++) {
            service.recordFailure("u" + i + "@x.com", null);
            clock.advance(Duration.ofSeconds(1));
        }
        assertThat(service.size()).isEqualTo(10);

        service.recordFailure("newest@x.com", null);

        // evicted down to 9 (90 % of 10), then the new key added
        assertThat(service.size()).isEqualTo(10);
        // oldest key (u0, u1 evicted: 10 -> 9 removes one) is gone; fail it 5x would restart at 1
        fail("u0@x.com", null, 4);
        assertThatCode(() -> service.checkAllowed("u0@x.com", null)).doesNotThrowAnyException();
        // newest survives
        fail("newest@x.com", null, 4);
        assertThatThrownBy(() -> service.checkAllowed("newest@x.com", null))
                .isInstanceOf(RateLimitedException.class);
    }

    @Test
    void recordFailure_existingKeyAtCap_doesNotEvict() {
        props.setMaxKeys(3);
        service.recordFailure("a@x.com", null);
        service.recordFailure("b@x.com", null);
        service.recordFailure("c@x.com", null);

        service.recordFailure("a@x.com", null);

        assertThat(service.size()).isEqualTo(3);
    }

    @Test
    void recordFailure_largerCap_evictsDownToNinetyPercent() {
        props.setMaxKeys(100);
        for (int i = 0; i < 100; i++) {
            service.recordFailure("u" + i + "@x.com", null);
            clock.advance(Duration.ofMillis(10));
        }

        service.recordFailure("extra@x.com", null);

        assertThat(service.size()).isEqualTo(91); // 90 kept + the new key
    }

    private void fail(String email, String ip, int times) {
        for (int i = 0; i < times; i++) {
            service.recordFailure(email, ip);
        }
    }

    /** Controllable clock for window boundaries. */
    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
