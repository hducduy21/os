package com.orivo.OS.service;

import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.RateLimitedException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Generic in-memory fixed-window rate limiter for public endpoints (SD-epic-10 §7). Check and increment of a key are
 * one atomic {@code compute}, so a parallel burst never passes more than {@code max} requests. Expired windows are
 * swept every 5 minutes; beyond {@link #MAX_KEYS} the windows ending first are evicted. Single instance only, and
 * counters are lost on restart (same as the login throttle). Keys are never logged.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RequestRateLimiter {

    /** Hard cap of tracked keys. */
    static final int MAX_KEYS = 100_000;
    /** Share of {@link #MAX_KEYS} kept after a cap eviction, so the O(n) eviction is amortised. */
    private static final double CAP_EVICTION_TARGET = 0.9;

    private final Map<Key, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;

    private record Key(String bucket, String value) {
    }

    private record Window(Instant end, int count) {
    }

    /**
     * Counts one request, or rejects it when the key already used up its window.
     *
     * @param bucket the limited action, e.g. {@code invite-view}
     * @param key    who is limited, e.g. {@link ClientIps#keyOf(String)}
     * @param max    requests allowed per window
     * @param window the window length, counted from the first request
     * @throws RateLimitedException {@code TOO_MANY_REQUESTS} with the seconds until the window ends
     */
    public void acquire(String bucket, String key, int max, Duration window) {
        Instant now = clock.instant();
        Key mapKey = new Key(bucket, key);
        if (!windows.containsKey(mapKey) && windows.size() >= MAX_KEYS) {
            enforceCap();
        }
        boolean[] allowed = new boolean[1];
        Window current = windows.compute(mapKey, (k, w) -> {
            Window open = w == null || !now.isBefore(w.end()) ? new Window(now.plus(window), 0) : w;
            allowed[0] = open.count() < max;
            return allowed[0] ? new Window(open.end(), open.count() + 1) : open;
        });
        if (!allowed[0]) {
            throw limitReached(bucket, now, current);
        }
    }

    /**
     * Rejects a request whose key already used up its window, without counting it. For an action with several limits:
     * check one limit here before counting another, so a request refused by one does not use up the other. Not atomic
     * with a following {@link #acquire}, which stays the binding check.
     *
     * @param bucket the limited action
     * @param key    who is limited
     * @param max    requests allowed per window
     * @throws RateLimitedException {@code TOO_MANY_REQUESTS} with the seconds until the window ends
     */
    public void requireAvailable(String bucket, String key, int max) {
        Instant now = clock.instant();
        Window current = windows.get(new Key(bucket, key));
        if (current != null && now.isBefore(current.end()) && current.count() >= max) {
            throw limitReached(bucket, now, current);
        }
    }

    /**
     * Removes expired windows.
     */
    @Scheduled(fixedDelay = 5, initialDelay = 5, timeUnit = TimeUnit.MINUTES)
    public void evictExpired() {
        Instant now = clock.instant();
        windows.values().removeIf(w -> !now.isBefore(w.end()));
    }

    /**
     * Number of tracked keys (for tests and diagnostics).
     *
     * @return the current map size
     */
    int size() {
        return windows.size();
    }

    private static RateLimitedException limitReached(String bucket, Instant now, Window window) {
        log.warn("limitReached - bucket={}", bucket);
        long millis = Duration.between(now, window.end()).toMillis();
        return new RateLimitedException(ErrorCode.TOO_MANY_REQUESTS, (millis + 999) / 1000);
    }

    private void enforceCap() {
        evictExpired();
        int size = windows.size();
        if (size < MAX_KEYS) {
            return;
        }
        windows.entrySet().stream()
                .sorted(Map.Entry.comparingByValue(Comparator.comparing(Window::end)))
                .limit(size - (long) (MAX_KEYS * CAP_EVICTION_TARGET))
                .map(Map.Entry::getKey)
                .toList()
                .forEach(windows::remove);
        log.warn("enforceCap - key cap {} reached, evicted oldest windows", MAX_KEYS);
    }
}
