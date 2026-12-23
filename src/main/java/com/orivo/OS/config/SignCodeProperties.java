package com.orivo.OS.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Binding for {@code app.sign-code.*} (US-119, SD-epic-3 §24.4): how many signing codes may be sent. The optional secret
 * ({@code app.sign-code.secret}) is deliberately not bound here: {@code SignCodes} reads it literally.
 *
 * @author Claude Code
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.sign-code")
public class SignCodeProperties {

    /** Codes sent per user and window. */
    private int maxPerUser = 10;

    /** Codes sent per client IP and window. */
    private int maxPerIp = 30;

    /** Window of both limits. */
    private Duration window = Duration.ofHours(1);
}
