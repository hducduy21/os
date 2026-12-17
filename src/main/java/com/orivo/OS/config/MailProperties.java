package com.orivo.OS.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/**
 * Binding for {@code app.mail.*} (SD-epic-5 §8). Env: {@code APP_MAIL_ENABLED}, {@code SMTP_HOST},
 * {@code SMTP_PORT}, {@code SMTP_USERNAME}, {@code SMTP_AUTH}, {@code SMTP_STARTTLS}, {@code SMTP_SSL},
 * {@code MAIL_FROM}, {@code MAIL_REPLY_TO}, {@code APP_MAIL_MAX_ATTEMPTS}, {@code APP_MAIL_WORKER_DELAY}.
 * <p>
 * The SMTP password ({@code app.mail.password} / {@code SMTP_PASSWORD}) is deliberately <b>not</b> bound here:
 * {@link MailConfig} reads it literally through {@link RawPropertyLookup} (BUG-051 rule), so it is never
 * placeholder-resolved, logged or exposed by a getter.
 *
 * @author Claude Code
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.mail")
public class MailProperties {

    /** Master switch; false -> nothing is queued, no sender and no worker are created. */
    private boolean enabled = false;

    /** SMTP host; blank counts as disabled. */
    private String host = "";

    /** SMTP port (Mailpit 1025, submission 587, implicit TLS 465). */
    private int port = 587;

    /** SMTP user name; blank -> no credentials are set. */
    private String username = "";

    /** Whether SMTP AUTH is used. */
    private boolean auth = true;

    /** Whether STARTTLS is enabled. */
    private boolean starttls = true;

    /** Whether implicit TLS (SMTPS, usually port 465) is used. */
    private boolean ssl = false;

    /** Sender address; required when mail is enabled (startup fails naming this property otherwise). */
    private String from = "";

    /** Optional Reply-To address. */
    private String replyTo = "";

    /** Attempts before an outbox row becomes FAILED. */
    private int maxAttempts = 3;

    /** Delay between two worker runs (end to start). */
    private Duration workerDelay = Duration.ofSeconds(15);

    /** Rows claimed per worker run. */
    private int batchSize = 20;

    /** Claim lease: a SENDING row whose lease has expired (worker crashed) is claimed again. */
    private Duration lease = Duration.ofMinutes(15);

    /** Delays before the 2nd, 3rd, … attempt; the last value repeats. */
    private List<Duration> backoff = List.of(Duration.ofMinutes(1), Duration.ofMinutes(5));

    /** SMTP connect/read/write timeout so a hanging server never blocks the worker for long. */
    private Duration timeout = Duration.ofSeconds(10);
}
