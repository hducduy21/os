package com.fis.OS.service;

/**
 * Login brute-force throttle (US-7, SD-epic-1 §3 US-7). Counts failed password logins per email and
 * per client IP in a fixed window from the first failure; a key that reached its threshold is locked
 * until its window ends. State is in memory (single instance only).
 *
 * @author Claude Code
 */
public interface LoginAttemptService {

    /**
     * Rejects the attempt when the email or the IP is locked. Must run before any user lookup or
     * password check.
     *
     * @param email the login email as sent (normalised internally: trimmed, lower-case)
     * @param ip    the client IP ({@code request.getRemoteAddr()}); null skips the IP key
     * @throws com.fis.OS.exception.RateLimitedException 429 {@code TOO_MANY_LOGIN_ATTEMPTS} with retry seconds
     */
    void checkAllowed(String email, String ip);

    /**
     * Counts one failed login (bad password or unknown email) for both the email and the IP key.
     *
     * @param email the login email as sent
     * @param ip    the client IP; null skips the IP key
     */
    void recordFailure(String email, String ip);

    /**
     * Clears the email counter after a successful login; the IP counter only decays with its window.
     *
     * @param email the login email as sent
     */
    void reset(String email);

    /**
     * Removes expired windows (memory bound); called by the scheduled sweep.
     */
    void evictExpired();
}
