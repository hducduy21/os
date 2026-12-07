package com.fis.OS.service.impl;

import com.fis.OS.config.LoginThrottleProperties;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.exception.RateLimitedException;
import com.fis.OS.service.LoginAttemptService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * In-memory {@link LoginAttemptService} (US-7): {@code ConcurrentHashMap} of keys
 * {@code email:<trimmed lower-case email>} and {@code ip:<remote address>} to a fixed window
 * {@code {start, failures}}. Expired windows are evicted lazily on access and by a 5-minute sweep;
 * beyond {@code max-keys} the oldest windows are evicted. Single instance only (state is not shared).
 *
 * @author Claude Code
 */
@Service
@Slf4j
public class InMemoryLoginAttemptService implements LoginAttemptService {

    static final String EMAIL_PREFIX = "email:";
    static final String IP_PREFIX = "ip:";

    /** Share of {@code max-keys} kept after a cap eviction, so the O(n) eviction is amortised. */
    private static final double CAP_EVICTION_TARGET = 0.9;

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final LoginThrottleProperties properties;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param properties throttle thresholds and window ({@code app.security.login.*})
     * @param clock      time source (injected for tests)
     * @author Claude Code
     */
    public InMemoryLoginAttemptService(LoginThrottleProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Fixed window of one key.
     *
     * @param start    time of the first failure of the window
     * @param failures failures counted in the window
     */
    record Window(Instant start, int failures) {
    }

    @Override
    public void checkAllowed(String email, String ip) {
        Instant now = clock.instant();
        long retry = Math.max(
                lockedSeconds(emailKey(email), properties.getMaxFailuresPerEmail(), now),
                ip == null ? 0 : lockedSeconds(ipKey(ip), properties.getMaxFailuresPerIp(), now));
        if (retry > 0) {
            log.warn("checkAllowed - login throttled, retryAfter={}s", retry);
            throw new RateLimitedException(ErrorCode.TOO_MANY_LOGIN_ATTEMPTS, retry);
        }
    }

    @Override
    public void recordFailure(String email, String ip) {
        Instant now = clock.instant();
        increment(emailKey(email), now);
        if (ip != null) {
            increment(ipKey(ip), now);
        }
    }

    @Override
    public void reset(String email) {
        windows.remove(emailKey(email));
    }

    /**
     * Scheduled sweep (every 5 minutes after the previous run) removing expired windows.
     *
     * @author Claude Code
     */
    @Override
    @Scheduled(fixedDelay = 5, initialDelay = 5, timeUnit = TimeUnit.MINUTES)
    public void evictExpired() {
        Instant now = clock.instant();
        int before = windows.size();
        windows.entrySet().removeIf(e -> isExpired(e.getValue(), now));
        int removed = before - windows.size();
        if (removed > 0) {
            log.debug("evictExpired - removed {} windows", removed);
        }
    }

    /**
     * Number of tracked keys (for tests and diagnostics).
     *
     * @return current map size
     * @author Claude Code
     */
    int size() {
        return windows.size();
    }

    /**
     * Seconds until the key is unlocked (rounded up), or 0 when it is not locked. An expired window
     * is removed on the way (lazy eviction).
     */
    private long lockedSeconds(String key, int maxFailures, Instant now) {
        Window w = windows.get(key);
        if (w == null) {
            return 0;
        }
        if (isExpired(w, now)) {
            windows.remove(key, w);
            return 0;
        }
        if (w.failures() < maxFailures) {
            return 0;
        }
        long millis = Duration.between(now, w.start().plus(properties.getWindow())).toMillis();
        return Math.max(1, (millis + 999) / 1000);
    }

    private void increment(String key, Instant now) {
        if (!windows.containsKey(key) && windows.size() >= properties.getMaxKeys()) {
            enforceCap(now);
        }
        windows.compute(key, (k, w) -> w == null || isExpired(w, now)
                ? new Window(now, 1)
                : new Window(w.start(), w.failures() + 1));
    }

    /** Drops expired windows; if still at the cap, drops the oldest windows down to 90 % of it. */
    private void enforceCap(Instant now) {
        evictExpired();
        int max = properties.getMaxKeys();
        if (windows.size() < max) {
            return;
        }
        int target = (int) (max * CAP_EVICTION_TARGET);
        int toRemove = windows.size() - target;
        windows.entrySet().stream()
                .sorted(Comparator.comparing(e -> e.getValue().start()))
                .limit(Math.max(1, toRemove))
                .map(Map.Entry::getKey)
                .toList()
                .forEach(windows::remove);
        log.warn("enforceCap - key cap {} reached, evicted oldest windows", max);
    }

    private boolean isExpired(Window w, Instant now) {
        return !now.isBefore(w.start().plus(properties.getWindow()));
    }

    private static String emailKey(String email) {
        return EMAIL_PREFIX + (email == null ? "" : email.trim().toLowerCase(Locale.ROOT));
    }

    private static String ipKey(String ip) {
        return IP_PREFIX + ip;
    }
}
