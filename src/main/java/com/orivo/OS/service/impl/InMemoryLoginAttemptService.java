package com.orivo.OS.service.impl;

import com.orivo.OS.config.LoginThrottleProperties;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.RateLimitedException;
import com.orivo.OS.service.LoginAttemptService;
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
 * {@code {start, failures}}; {@code failures} counts failed attempts plus in-flight reservations
 * (BUG-050: check and increment are one atomic {@code compute} per key). Expired windows are evicted lazily on access and by a 5-minute sweep;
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

    /**
     * Atomically reserves one attempt on the email key, then on the IP key (BUG-050). Each key is
     * checked and incremented inside one {@code ConcurrentHashMap.compute}, so a parallel burst can
     * pass at most {@code max} attempts per key. If the IP key is locked the email reservation is
     * undone before the 429.
     *
     * @author Claude Code
     */
    @Override
    public Attempt tryAcquire(String email, String ip) {
        Instant now = clock.instant();
        String emailKey = emailKey(email);
        String ipKey = ip == null ? null : ipKey(ip);

        Instant emailStart = reserve(emailKey, properties.getMaxFailuresPerEmail(), now);
        if (emailStart == null) {
            long retry = Math.max(
                    lockedSeconds(emailKey, properties.getMaxFailuresPerEmail(), now),
                    ipKey == null ? 0 : lockedSeconds(ipKey, properties.getMaxFailuresPerIp(), now));
            throw throttled(retry);
        }
        Instant ipStart = null;
        if (ipKey != null) {
            ipStart = reserve(ipKey, properties.getMaxFailuresPerIp(), now);
            if (ipStart == null) {
                unreserve(emailKey, emailStart);
                throw throttled(lockedSeconds(ipKey, properties.getMaxFailuresPerIp(), now));
            }
        }
        return new Attempt(email, emailKey, emailStart, ipKey, ipStart);
    }

    @Override
    public void onSuccess(Attempt attempt) {
        windows.remove(attempt.emailKey());
        if (attempt.ipKey() != null) {
            unreserve(attempt.ipKey(), attempt.ipStart());
        }
    }

    @Override
    public void release(Attempt attempt) {
        unreserve(attempt.emailKey(), attempt.emailStart());
        if (attempt.ipKey() != null) {
            unreserve(attempt.ipKey(), attempt.ipStart());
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

    /**
     * Atomic check-and-increment of one key: returns the start of the window the slot was reserved
     * in, or null when the key is locked (count already >= max, nothing changed). An expired window
     * restarts at {@code now}.
     */
    private Instant reserve(String key, int maxFailures, Instant now) {
        if (!windows.containsKey(key) && windows.size() >= properties.getMaxKeys()) {
            enforceCap(now);
        }
        Instant[] reserved = new Instant[1];
        windows.compute(key, (k, w) -> {
            if (w == null || isExpired(w, now)) {
                reserved[0] = now;
                return new Window(now, 1);
            }
            if (w.failures() >= maxFailures) {
                return w;
            }
            reserved[0] = w.start();
            return new Window(w.start(), w.failures() + 1);
        });
        return reserved[0];
    }

    /**
     * Atomically gives back one reserved slot, only if the key still holds the window the slot was
     * taken from (a reset or expiry in between makes this a no-op). A window dropping to 0 is removed.
     */
    private void unreserve(String key, Instant windowStart) {
        windows.computeIfPresent(key, (k, w) -> {
            if (!w.start().equals(windowStart)) {
                return w;
            }
            return w.failures() <= 1 ? null : new Window(w.start(), w.failures() - 1);
        });
    }

    private static RateLimitedException throttled(long retrySeconds) {
        log.warn("tryAcquire - login throttled, retryAfter={}s", retrySeconds);
        return new RateLimitedException(ErrorCode.TOO_MANY_LOGIN_ATTEMPTS, Math.max(1, retrySeconds));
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
