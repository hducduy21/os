package com.orivo.OS.service.impl;

import com.orivo.OS.config.LoginThrottleProperties;
import com.orivo.OS.config.SchedulingConfig;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.RateLimitedException;
import com.orivo.OS.service.LoginAttemptService.Attempt;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.io.FileSystemResource;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.scheduling.config.FixedDelayTask;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link InMemoryLoginAttemptService} (US-7, BUG-050 atomic reservations) with a
 * controllable clock.
 *
 * @author Claude Code
 */
class InMemoryLoginAttemptServiceTest {

    private static final String IP = "10.0.0.1";
    private static final Instant T0 = Instant.parse("2026-12-07T10:00:00Z");

    private MutableClock clock;
    private LoginThrottleProperties props;
    private InMemoryLoginAttemptService service;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(T0);
        props = new LoginThrottleProperties();
        props.setMaxFailuresPerEmail(5);
        props.setMaxFailuresPerIp(20);
        props.setWindow(Duration.ofMinutes(15));
        props.setMaxKeys(100);
        service = new InMemoryLoginAttemptService(props, clock);
    }

    // ---- tryAcquire ----

    @Test
    void tryAcquire_fresh_returnsAttemptWithNormalisedKeysAndWindowStarts() {
        Attempt a = service.tryAcquire("  Alice@X.com ", IP);

        assertThat(a.email()).isEqualTo("  Alice@X.com ");
        assertThat(a.emailKey()).isEqualTo("email:alice@x.com");
        assertThat(a.emailStart()).isEqualTo(T0);
        assertThat(a.ipKey()).isEqualTo("ip:" + IP);
        assertThat(a.ipStart()).isEqualTo(T0);
        assertThat(service.size()).isEqualTo(2);
    }

    @Test
    void tryAcquire_nullIp_onlyEmailKeyReserved() {
        Attempt a = service.tryAcquire("a@x.com", null);

        assertThat(a.ipKey()).isNull();
        assertThat(a.ipStart()).isNull();
        assertThat(service.size()).isEqualTo(1);
    }

    @Test
    void tryAcquire_laterReservationInSameWindow_keepsWindowStart() {
        service.tryAcquire("a@x.com", IP);
        clock.advance(Duration.ofMinutes(3));

        Attempt second = service.tryAcquire("a@x.com", IP);

        assertThat(second.emailStart()).isEqualTo(T0);
        assertThat(second.ipStart()).isEqualTo(T0);
    }

    @Test
    void tryAcquire_fiveSequentialReservations_locksSixthWithWindowRemainder() {
        acquire("a@x.com", IP, 5);
        clock.advance(Duration.ofMinutes(5));

        assertThatThrownBy(() -> service.tryAcquire("a@x.com", IP))
                .isInstanceOfSatisfying(RateLimitedException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_LOGIN_ATTEMPTS);
                    assertThat(e.getRetryAfterSeconds()).isEqualTo(600);
                });
    }

    @Test
    void tryAcquire_fourReservations_fifthPasses() {
        acquire("a@x.com", IP, 4);

        assertThatCode(() -> service.tryAcquire("a@x.com", IP)).doesNotThrowAnyException();
    }

    @Test
    void tryAcquire_lockedEmail_doesNotReserveIpSlot() {
        acquire("a@x.com", null, 5);

        assertThatThrownBy(() -> service.tryAcquire("a@x.com", IP)).isInstanceOf(RateLimitedException.class);

        assertThat(service.size()).isEqualTo(1); // no ip key created
    }

    @Test
    void tryAcquire_lockedEmailAndLockedIp_retryIsTheLongerOfBoth() {
        acquire("a@x.com", null, 5);              // email window from T0
        clock.advance(Duration.ofMinutes(10));
        for (int i = 0; i < 20; i++) {
            service.tryAcquire("u" + i + "@x.com", IP); // ip window from T0+10m
        }

        assertThatThrownBy(() -> service.tryAcquire("a@x.com", IP))
                .isInstanceOfSatisfying(RateLimitedException.class,
                        e -> assertThat(e.getRetryAfterSeconds()).isEqualTo(900));
    }

    @Test
    void tryAcquire_retryAfterRoundsUp() {
        acquire("a@x.com", IP, 5);
        clock.advance(Duration.ofMinutes(15).minusMillis(1500));

        assertThatThrownBy(() -> service.tryAcquire("a@x.com", IP))
                .isInstanceOfSatisfying(RateLimitedException.class,
                        e -> assertThat(e.getRetryAfterSeconds()).isEqualTo(2));
    }

    @Test
    void tryAcquire_oneMillisBeforeWindowEnd_stillLockedMinOneSecond() {
        acquire("a@x.com", IP, 5);
        clock.advance(Duration.ofMinutes(15).minusMillis(1));

        assertThatThrownBy(() -> service.tryAcquire("a@x.com", IP))
                .isInstanceOfSatisfying(RateLimitedException.class,
                        e -> assertThat(e.getRetryAfterSeconds()).isEqualTo(1));
    }

    @Test
    void tryAcquire_exactlyAtWindowEnd_restartsWindowAtOne() {
        acquire("a@x.com", IP, 5);
        clock.advance(Duration.ofMinutes(15));

        Attempt a = service.tryAcquire("a@x.com", IP);

        assertThat(a.emailStart()).isEqualTo(clock.instant());
        assertThat(a.ipStart()).isEqualTo(clock.instant());
        assertThat(service.size()).isEqualTo(2);
        assertThat(remainingEmailSlots("a@x.com")).isEqualTo(4); // new window counts 1
    }

    @Test
    void tryAcquire_afterWindowExpiryWithFourReservations_startsNewWindowAtOne() {
        acquire("a@x.com", IP, 4);
        clock.advance(Duration.ofMinutes(15));

        acquire("a@x.com", IP, 4);

        assertThatCode(() -> service.tryAcquire("a@x.com", IP)).doesNotThrowAnyException();
        assertThatThrownBy(() -> service.tryAcquire("a@x.com", IP)).isInstanceOf(RateLimitedException.class);
    }

    @Test
    void tryAcquire_windowIsFixedFromFirstReservation() {
        service.tryAcquire("a@x.com", IP);
        clock.advance(Duration.ofMinutes(14));
        acquire("a@x.com", IP, 4); // 5th at minute 14 does not extend the window
        clock.advance(Duration.ofMinutes(1));

        assertThatCode(() -> service.tryAcquire("a@x.com", IP)).doesNotThrowAnyException();
    }

    @Test
    void tryAcquire_emailIsTrimmedAndCaseInsensitive() {
        service.tryAcquire("  Alice@X.com ", null);
        service.tryAcquire("alice@x.COM", null);
        service.tryAcquire("ALICE@x.com", null);
        service.tryAcquire("alice@x.com ", null);
        service.tryAcquire(" alice@x.com", null);

        assertThatThrownBy(() -> service.tryAcquire("alice@x.com", null))
                .isInstanceOf(RateLimitedException.class);
        assertThat(service.size()).isEqualTo(1);
    }

    @Test
    void tryAcquire_otherEmailAndOtherIpUnaffected() {
        acquire("a@x.com", IP, 5);

        assertThatCode(() -> service.tryAcquire("b@x.com", "10.0.0.2")).doesNotThrowAnyException();
    }

    @Test
    void tryAcquire_lockedEmailFromOtherIp_stillThrows() {
        acquire("a@x.com", IP, 5);

        assertThatThrownBy(() -> service.tryAcquire("a@x.com", "10.0.0.2"))
                .isInstanceOf(RateLimitedException.class);
    }

    @Test
    void tryAcquire_ipReachesMaxAcrossEmails_locksAnyEmailOnThatIp() {
        for (int i = 0; i < 20; i++) {
            service.tryAcquire("user" + i + "@x.com", IP);
        }

        assertThatThrownBy(() -> service.tryAcquire("fresh@x.com", IP))
                .isInstanceOf(RateLimitedException.class);
        assertThatCode(() -> service.tryAcquire("fresh@x.com", "10.0.0.2")).doesNotThrowAnyException();
    }

    @Test
    void tryAcquire_ipOneBelowMax_passes() {
        for (int i = 0; i < 19; i++) {
            service.tryAcquire("user" + i + "@x.com", IP);
        }

        assertThatCode(() -> service.tryAcquire("fresh@x.com", IP)).doesNotThrowAnyException();
    }

    @Test
    void tryAcquire_ipLocked_givesBackEmailSlotAndRemovesNewEmailWindow() {
        for (int i = 0; i < 20; i++) {
            service.tryAcquire("user" + i + "@x.com", IP);
        }
        assertThat(service.size()).isEqualTo(21);
        clock.advance(Duration.ofMinutes(5));

        assertThatThrownBy(() -> service.tryAcquire("fresh@x.com", IP))
                .isInstanceOfSatisfying(RateLimitedException.class,
                        e -> assertThat(e.getRetryAfterSeconds()).isEqualTo(600));

        assertThat(service.size()).isEqualTo(21); // email:fresh reserved then removed again
    }

    @Test
    void tryAcquire_ipLocked_emailCountUnchanged() {
        acquire("a@x.com", "10.0.0.9", 4); // email count 4 from another IP
        for (int i = 0; i < 20; i++) {
            service.tryAcquire("user" + i + "@x.com", IP);
        }

        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> service.tryAcquire("a@x.com", IP)).isInstanceOf(RateLimitedException.class);
        }

        assertThat(remainingEmailSlots("a@x.com")).isEqualTo(1);
    }

    // ---- onSuccess ----

    @Test
    void onSuccess_removesEmailWindowAndReleasesIpSlotOnly() {
        for (int i = 0; i < 3; i++) {
            service.tryAcquire("u" + i + "@x.com", IP);
        }
        acquire("alice@x.com", IP, 3);
        Attempt last = service.tryAcquire("Alice@x.com", IP); // ip count 7, email 4

        service.onSuccess(last);

        assertThat(remainingEmailSlots("alice@x.com")).isEqualTo(5); // email window removed
        assertThat(remainingIpSlots(IP)).isEqualTo(14);              // 20 - 6
        assertThat(remainingEmailSlots("u0@x.com")).isEqualTo(4);    // other emails untouched
    }

    @Test
    void onSuccess_nullIp_removesEmailWindow() {
        Attempt a = service.tryAcquire("a@x.com", null);

        service.onSuccess(a);

        assertThat(service.size()).isZero();
    }

    @Test
    void onSuccess_soleIpReservation_removesIpWindow() {
        Attempt a = service.tryAcquire("a@x.com", IP);

        service.onSuccess(a);

        assertThat(service.size()).isZero();
    }

    @Test
    void onSuccess_ipWindowExpiredSinceReservation_leavesNewIpWindowUntouched() {
        Attempt old = service.tryAcquire("a@x.com", IP);
        clock.advance(Duration.ofMinutes(15));
        service.tryAcquire("b@x.com", IP); // new ip window, count 1

        service.onSuccess(old);

        assertThat(remainingIpSlots(IP)).isEqualTo(19);
    }

    // ---- release ----

    @Test
    void release_decrementsBothKeys() {
        acquire("a@x.com", IP, 2);
        Attempt a = service.tryAcquire("a@x.com", IP); // email 3, ip 3

        service.release(a);

        assertThat(remainingEmailSlots("a@x.com")).isEqualTo(3);
        assertThat(remainingIpSlots(IP)).isEqualTo(18);
    }

    @Test
    void release_lastSlot_removesBothWindows() {
        Attempt a = service.tryAcquire("a@x.com", IP);

        service.release(a);

        assertThat(service.size()).isZero();
    }

    @Test
    void release_nullIp_decrementsEmailOnly() {
        Attempt a = service.tryAcquire("a@x.com", null);

        service.release(a);

        assertThat(service.size()).isZero();
    }

    @Test
    void release_lockedEmail_unlocksOneSlot() {
        acquire("a@x.com", IP, 4);
        Attempt fifth = service.tryAcquire("a@x.com", IP);
        assertThatThrownBy(() -> service.tryAcquire("a@x.com", IP)).isInstanceOf(RateLimitedException.class);

        service.release(fifth);

        assertThatCode(() -> service.tryAcquire("a@x.com", IP)).doesNotThrowAnyException();
    }

    @Test
    void release_afterEmailResetAndNewWindow_isNoopForEmail() {
        Attempt old = service.tryAcquire("a@x.com", IP);
        service.reset("a@x.com");
        clock.advance(Duration.ofSeconds(10));
        service.tryAcquire("a@x.com", IP); // new email window (count 1), ip count 2

        service.release(old);

        assertThat(remainingEmailSlots("a@x.com")).isEqualTo(4); // new email window untouched
        assertThat(remainingIpSlots(IP)).isEqualTo(19);           // ip window unchanged -> decremented
    }

    @Test
    void release_afterEmailReset_noWindow_isNoop() {
        Attempt a = service.tryAcquire("a@x.com", null);
        service.reset("a@x.com");

        service.release(a);

        assertThat(service.size()).isZero();
    }

    @Test
    void release_afterWindowExpiryAndRestart_isNoop() {
        Attempt old = service.tryAcquire("a@x.com", IP);
        clock.advance(Duration.ofMinutes(15));
        service.tryAcquire("a@x.com", IP); // both windows restarted at count 1

        service.release(old);

        assertThat(remainingEmailSlots("a@x.com")).isEqualTo(4);
        assertThat(remainingIpSlots(IP)).isEqualTo(19);
    }

    // ---- reset ----

    @Test
    void reset_clearsEmailCounterOnly() {
        for (int i = 0; i < 19; i++) {
            service.tryAcquire("u" + i + "@x.com", IP);
        }
        service.tryAcquire("a@x.com", IP); // ip now 20 -> locked
        assertThatThrownBy(() -> service.tryAcquire("a@x.com", IP)).isInstanceOf(RateLimitedException.class);

        service.reset("  A@x.com ");

        assertThatThrownBy(() -> service.tryAcquire("a@x.com", IP)).isInstanceOf(RateLimitedException.class);
        assertThatCode(() -> service.tryAcquire("a@x.com", "10.0.0.9")).doesNotThrowAnyException();
    }

    @Test
    void reset_afterEmailLock_unlocksEmail() {
        acquire("a@x.com", IP, 5);

        service.reset("a@x.com");

        assertThatCode(() -> service.tryAcquire("a@x.com", IP)).doesNotThrowAnyException();
    }

    @Test
    void reset_unknownEmail_isNoop() {
        assertThatCode(() -> service.reset("nobody@x.com")).doesNotThrowAnyException();
        assertThat(service.size()).isZero();
    }

    // ---- evictExpired / cap ----

    @Test
    void evictExpired_removesOnlyExpiredWindows() {
        service.tryAcquire("old@x.com", "1.1.1.1");
        clock.advance(Duration.ofMinutes(10));
        service.tryAcquire("new@x.com", "2.2.2.2");
        clock.advance(Duration.ofMinutes(5)); // old windows exactly expired, new ones 5 min old

        service.evictExpired();

        assertThat(service.size()).isEqualTo(2); // email:new + ip:2.2.2.2
    }

    @Test
    void evictExpired_nothingExpired_keepsAll() {
        service.tryAcquire("a@x.com", IP);

        service.evictExpired();

        assertThat(service.size()).isEqualTo(2);
    }

    @Test
    void tryAcquire_atMaxKeysWithExpired_sweepsExpiredFirstAndKeepsFresh() {
        props.setMaxKeys(10);
        for (int i = 0; i < 10; i++) {
            service.tryAcquire("old" + i + "@x.com", null);
        }
        clock.advance(Duration.ofMinutes(15));

        service.tryAcquire("new@x.com", null);

        assertThat(service.size()).isEqualTo(1);
    }

    @Test
    void tryAcquire_atMaxKeysAllFresh_evictsOldestDownToNinetyPercent() {
        props.setMaxKeys(10);
        for (int i = 0; i < 10; i++) {
            service.tryAcquire("u" + i + "@x.com", null);
            clock.advance(Duration.ofSeconds(1));
        }
        assertThat(service.size()).isEqualTo(10);

        service.tryAcquire("newest@x.com", null);

        // evicted down to 9 (90 % of 10), then the new key added
        assertThat(service.size()).isEqualTo(10);
        // newest survives with count 1
        acquire("newest@x.com", null, 4);
        assertThatThrownBy(() -> service.tryAcquire("newest@x.com", null))
                .isInstanceOf(RateLimitedException.class);
    }

    @Test
    void tryAcquire_existingKeyAtCap_doesNotEvict() {
        props.setMaxKeys(3);
        service.tryAcquire("a@x.com", null);
        service.tryAcquire("b@x.com", null);
        service.tryAcquire("c@x.com", null);

        service.tryAcquire("a@x.com", null);

        assertThat(service.size()).isEqualTo(3);
    }

    @Test
    void tryAcquire_largerCap_evictsDownToNinetyPercent() {
        for (int i = 0; i < 100; i++) {
            service.tryAcquire("u" + i + "@x.com", null);
            clock.advance(Duration.ofMillis(10));
        }

        service.tryAcquire("extra@x.com", null);

        assertThat(service.size()).isEqualTo(91); // 90 kept + the new key
    }

    // ---- concurrency (BUG-050) ----

    @Test
    void tryAcquire_parallelBurstOnOneEmail_exactlyMaxAcquired_repeated() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(10);
        try {
            for (int round = 0; round < 100; round++) {
                InMemoryLoginAttemptService fresh = new InMemoryLoginAttemptService(props, clock);
                List<Boolean> results = burst(pool, 10, i -> fresh.tryAcquire("victim@x.com", "10.0.0." + i));

                assertThat(results.stream().filter(ok -> ok).count()).as("round %d acquired", round).isEqualTo(5);
                assertThat(results.stream().filter(ok -> !ok).count()).as("round %d rejected", round).isEqualTo(5);
                assertThatThrownBy(() -> fresh.tryAcquire("victim@x.com", "10.0.0.99"))
                        .isInstanceOf(RateLimitedException.class);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void tryAcquire_parallelBurstOnOneIp_exactlyMaxAcquiredAndRejectedEmailSlotsGivenBack_repeated()
            throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(30);
        try {
            for (int round = 0; round < 100; round++) {
                InMemoryLoginAttemptService fresh = new InMemoryLoginAttemptService(props, clock);
                List<Boolean> results = burst(pool, 30, i -> fresh.tryAcquire("u" + i + "@x.com", IP));

                assertThat(results.stream().filter(ok -> ok).count()).as("round %d acquired", round).isEqualTo(20);
                // 20 email keys + 1 ip key: the 10 rejected emails' slots were given back
                assertThat(fresh.size()).as("round %d keys", round).isEqualTo(21);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void release_parallelOnAllReservations_removesWindows() throws Exception {
        List<Attempt> attempts = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            attempts.add(service.tryAcquire("a@x.com", IP));
        }
        ExecutorService pool = Executors.newFixedThreadPool(5);
        try {
            burst(pool, 5, i -> service.release(attempts.get(i)));
        } finally {
            pool.shutdownNow();
        }

        assertThat(service.size()).isZero();
    }

    // ---- restart, volume, cap, sweep, scheduling (TC-US7-033 / TC-US7-034) ----

    @Test
    void newInstance_afterEmailAndIpLocked_allowsBoth() {
        acquire("a@x.com", null, 5);
        for (int i = 0; i < 20; i++) {
            service.tryAcquire("u" + i + "@x.com", IP);
        }
        assertThatThrownBy(() -> service.tryAcquire("a@x.com", null)).isInstanceOf(RateLimitedException.class);
        assertThatThrownBy(() -> service.tryAcquire("b@x.com", IP)).isInstanceOf(RateLimitedException.class);

        InMemoryLoginAttemptService restarted = new InMemoryLoginAttemptService(props, clock);

        assertThatCode(() -> restarted.tryAcquire("a@x.com", IP)).doesNotThrowAnyException();
    }

    @Test
    void tryAcquire_thousandDistinctUnknownEmails_noExceptionAndOneKeyEach() {
        props.setMaxKeys(100_000);

        assertThatCode(() -> {
            for (int i = 0; i < 1000; i++) {
                service.tryAcquire("unknown" + i + "@x.com", null);
            }
        }).doesNotThrowAnyException();

        assertThat(service.size()).isEqualTo(1000);
    }

    @Test
    void tryAcquire_beyondSmallCap_neverExceedsCap_oldestAllowedAgain_newestLockHolds() {
        props.setMaxKeys(10);
        acquire("oldest@x.com", null, 5);
        for (int i = 0; i < 30; i++) {
            clock.advance(Duration.ofSeconds(1));
            service.tryAcquire("u" + i + "@x.com", null);
            assertThat(service.size()).isLessThanOrEqualTo(10);
        }
        clock.advance(Duration.ofSeconds(1));
        acquire("newest@x.com", null, 5);
        clock.advance(Duration.ofSeconds(1));
        service.tryAcquire("one-more@x.com", null);

        assertThat(service.size()).isLessThanOrEqualTo(10);
        assertThatThrownBy(() -> service.tryAcquire("newest@x.com", null))
                .isInstanceOf(RateLimitedException.class);
        assertThatCode(() -> service.tryAcquire("oldest@x.com", null)).doesNotThrowAnyException();
    }

    @Test
    void evictExpired_removesExpiredLockedKeyAndKeepsLiveLockedKey() {
        acquire("expired@x.com", null, 5);
        clock.advance(Duration.ofMinutes(10));
        acquire("locked@x.com", null, 5);
        service.tryAcquire("live@x.com", null);
        clock.advance(Duration.ofMinutes(5));

        service.evictExpired();

        assertThat(service.size()).isEqualTo(2);
        assertThatThrownBy(() -> service.tryAcquire("locked@x.com", null))
                .isInstanceOf(RateLimitedException.class);
        assertThat(remainingEmailSlots("live@x.com")).isEqualTo(4);
    }

    @Test
    void maxKeys_defaultsTo100000_inPropertiesAndApplicationYml() {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new FileSystemResource("src/main/resources/application.yml"));

        assertThat(new LoginThrottleProperties().getMaxKeys()).isEqualTo(100_000);
        assertThat(yaml.getObject().getProperty("app.security.login.max-keys"))
                .isEqualTo("${APP_SECURITY_LOGIN_MAX_KEYS:100000}");
    }

    @Test
    void evictExpired_isRegisteredAsFiveMinuteSweep() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.register(SchedulingConfig.class);
            context.registerBean(InMemoryLoginAttemptService.class, () -> service);
            context.refresh();

            var tasks = context.getBean(ScheduledAnnotationBeanPostProcessor.class).getScheduledTasks();

            assertThat(tasks).singleElement().satisfies(scheduled -> {
                assertThat(scheduled.getTask().toString()).endsWith("InMemoryLoginAttemptService.evictExpired");
                assertThat(scheduled.getTask()).isInstanceOfSatisfying(FixedDelayTask.class, task -> {
                    assertThat(task.getIntervalDuration()).isEqualTo(Duration.ofMinutes(5));
                    assertThat(task.getInitialDelayDuration()).isEqualTo(Duration.ofMinutes(5));
                });
            });
        }
    }

    @Test
    void tryAcquire_parallelDistinctKeysAtCap_staysBounded() throws Exception {
        int threads = 16;
        props.setMaxKeys(50);
        for (int i = 0; i < 50; i++) {
            service.tryAcquire("seed" + i + "@x.com", null);
        }
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            for (int round = 0; round < 50; round++) {
                int r = round;
                List<Boolean> results = burst(pool, threads,
                        i -> service.tryAcquire("r" + r + "-" + i + "@x.com", null));

                assertThat(results).containsOnly(true);
                // the cap check is not atomic with the insert: at most one extra key per in-flight thread
                assertThat(service.size()).as("round %d keys", r).isLessThanOrEqualTo(50 + threads);
            }
        } finally {
            pool.shutdownNow();
        }
        service.tryAcquire("after@x.com", null);

        assertThat(service.size()).isLessThanOrEqualTo(50);
    }

    // ---- helpers ----

    /** Runs {@code task(i)} on {@code n} threads released together; true = no RateLimitedException. */
    private static List<Boolean> burst(ExecutorService pool, int n, IndexedTask task) throws Exception {
        CountDownLatch ready = new CountDownLatch(n);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int idx = i;
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    task.run(idx);
                    return true;
                } catch (RateLimitedException e) {
                    return false;
                }
            }));
        }
        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        List<Boolean> results = new ArrayList<>();
        for (Future<Boolean> f : futures) {
            results.add(f.get(5, TimeUnit.SECONDS));
        }
        return results;
    }

    @FunctionalInterface
    private interface IndexedTask {
        void run(int index);
    }

    private void acquire(String email, String ip, int times) {
        for (int i = 0; i < times; i++) {
            service.tryAcquire(email, ip);
        }
    }

    /** Free slots on the email key (probes with null IP; consumes them, so call last). */
    private int remainingEmailSlots(String email) {
        int n = 0;
        while (n < 100) {
            try {
                service.tryAcquire(email, null);
                n++;
            } catch (RateLimitedException e) {
                return n;
            }
        }
        return n;
    }

    /** Free slots on the IP key (probes with distinct fresh emails; consumes them, so call last). */
    private int remainingIpSlots(String ip) {
        int n = 0;
        while (n < 100) {
            try {
                service.tryAcquire("probe" + n + "@probe.test", ip);
                n++;
            } catch (RateLimitedException e) {
                return n;
            }
        }
        return n;
    }

    /** Controllable clock for window boundaries. */
    private static final class MutableClock extends Clock {
        private volatile Instant now;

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
