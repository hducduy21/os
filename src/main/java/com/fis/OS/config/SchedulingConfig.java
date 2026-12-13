package com.fis.OS.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables Spring's {@code @Scheduled} support (first introduced by US-7 for the login-throttle sweep).
 * Uses the default single-threaded scheduler; keep scheduled jobs short and non-blocking.
 *
 * @author Claude Code
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
