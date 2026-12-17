package com.orivo.OS.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Binding for {@code app.security.login.*}: thresholds of the in-memory login throttle (US-7).
 * Env vars: {@code APP_SECURITY_LOGIN_MAX_FAILURES_PER_EMAIL}, {@code APP_SECURITY_LOGIN_MAX_FAILURES_PER_IP},
 * {@code APP_SECURITY_LOGIN_WINDOW} (ISO-8601, e.g. {@code PT1M}), {@code APP_SECURITY_LOGIN_MAX_KEYS}.
 *
 * @author Claude Code
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.security.login")
public class LoginThrottleProperties {

    /** Failed logins per email (trimmed, lower-case) within one window before the email is locked. */
    private int maxFailuresPerEmail = 5;

    /** Failed logins per client IP within one window before the IP is locked. */
    private int maxFailuresPerIp = 20;

    /** Fixed window length, counted from the first failure of a key; the lock lasts until the window ends. */
    private Duration window = Duration.ofMinutes(15);

    /** Hard cap of tracked keys (emails + IPs); the oldest windows are evicted beyond it. */
    private int maxKeys = 100_000;
}
