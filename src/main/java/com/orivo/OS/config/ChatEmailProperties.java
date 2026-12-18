package com.orivo.OS.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Binding for {@code app.chat-email.*} (US-58, SD-epic-5 §14.3/§14.6): batched email of unread chat messages.
 * Env: {@code APP_CHAT_EMAIL_ENABLED}, {@code APP_CHAT_EMAIL_DELAY}, {@code APP_CHAT_EMAIL_SCAN_DELAY},
 * {@code APP_CHAT_EMAIL_BATCH_SIZE} (declared as placeholders in {@code application.yml}).
 *
 * @author Claude Code
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.chat-email")
public class ChatEmailProperties {

    /** Whether the scan job runs at all. */
    private boolean enabled = true;
    /** How long a message stays unread before it is emailed (window length). */
    private Duration delay = Duration.ofMinutes(5);
    /** Pause between two scans. */
    private Duration scanDelay = Duration.ofMinutes(1);
    /** Maximum members processed per scan. */
    private int batchSize = 200;
}
