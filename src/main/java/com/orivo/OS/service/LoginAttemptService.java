package com.orivo.OS.service;

import java.time.Instant;

/**
 * Login brute-force throttle (US-7, SD-epic-1 §3 US-7). Counts failed password logins per email and
 * per client IP in a fixed window from the first attempt; a key that reached its threshold is locked
 * until its window ends. State is in memory (single instance only).
 *
 * <p>Concurrency (BUG-050): every login attempt atomically <em>reserves</em> one slot on the email and
 * IP keys before the password is checked ({@link #tryAcquire}), so a parallel burst can never evaluate
 * more passwords than the limit. A reserved slot counts as a failure unless the attempt is settled as
 * not-a-failure: {@link #onSuccess} (email reset, IP slot released) or {@link #release} (e.g. correct
 * password of a BANNED/INACTIVE user, unexpected error).
 *
 * @author Claude Code
 */
public interface LoginAttemptService {

    /**
     * Atomically checks the email and IP keys and reserves one attempt on each. Must run before any
     * user lookup or password check. A key whose count (failures + in-flight reservations) already
     * reached its threshold is locked; nothing is reserved then.
     *
     * @param email the login email as sent (normalised internally: trimmed, lower-case)
     * @param ip    the client IP ({@code request.getRemoteAddr()}); null skips the IP key
     * @return the reservation, to settle with {@link #onSuccess} or {@link #release}; left unsettled it
     *         stays counted as a failure
     * @throws com.orivo.OS.exception.RateLimitedException 429 {@code TOO_MANY_LOGIN_ATTEMPTS} with retry seconds
     */
    Attempt tryAcquire(String email, String ip);

    /**
     * Settles a successful login: clears the email counter and releases the IP reservation (the IP
     * counter otherwise only decays with its window).
     *
     * @param attempt the reservation from {@link #tryAcquire}
     */
    void onSuccess(Attempt attempt);

    /**
     * Undoes the reservation on both keys: the attempt is not counted as a failure. No-op for a key
     * whose window was reset or expired since the reservation.
     *
     * @param attempt the reservation from {@link #tryAcquire}
     */
    void release(Attempt attempt);

    /**
     * Clears the email counter.
     *
     * @param email the login email as sent
     */
    void reset(String email);

    /**
     * Removes expired windows (memory bound); called by the scheduled sweep.
     */
    void evictExpired();

    /**
     * One reserved login attempt.
     *
     * @param email      the login email as sent
     * @param emailKey   reserved email key
     * @param emailStart start of the email window the slot was reserved in
     * @param ipKey      reserved IP key, null when no IP was given
     * @param ipStart    start of the IP window the slot was reserved in, null when no IP was given
     */
    record Attempt(String email, String emailKey, Instant emailStart, String ipKey, Instant ipStart) {
    }
}
