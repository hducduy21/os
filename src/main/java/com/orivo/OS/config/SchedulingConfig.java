package com.orivo.OS.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables Spring's {@code @Scheduled} support (first introduced by US-7 for the login-throttle sweep).
 * Uses Boot's scheduler with {@code spring.task.scheduling.pool.size} = 2 (US-51: the email outbox worker may wait
 * on SMTP timeouts); keep scheduled jobs short and non-blocking.
 *
 * @author Claude Code
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
