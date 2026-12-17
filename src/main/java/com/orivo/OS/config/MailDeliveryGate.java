package com.orivo.OS.config;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import lombok.extern.slf4j.Slf4j;

/**
 * Single answer to "may an email be queued and sent?" (SD-epic-5 §7, §11.5): {@code app.mail.enabled} and a
 * non-blank {@code app.mail.host}. When the gate is open, {@code app.mail.from} (and {@code app.mail.reply-to}
 * when set) must be valid addresses, otherwise startup fails with an exception naming the property only (no
 * value). Logs {@code mail enabled=…, host set=…} once, never values. Created by {@link MailConfig}.
 *
 * @author Claude Code
 */
@Slf4j
public class MailDeliveryGate {

    private final boolean enabled;

    /**
     * Evaluates and validates the mail settings.
     *
     * @param properties the bound {@code app.mail.*} properties
     * @throws IllegalStateException when mail is enabled and the sender (or reply-to) is blank or invalid
     * @author Claude Code
     */
    public MailDeliveryGate(MailProperties properties) {
        boolean hostSet = properties.getHost() != null && !properties.getHost().isBlank();
        this.enabled = MailEnabledCondition.isOpen(properties.isEnabled(), properties.getHost());
        log.info("mail enabled={}, host set={}, delivery active={}", properties.isEnabled(), hostSet, enabled);
        if (enabled) {
            requireAddress("app.mail.from (MAIL_FROM)", properties.getFrom(), true);
            requireAddress("app.mail.reply-to (MAIL_REPLY_TO)", properties.getReplyTo(), false);
        }
    }

    /**
     * Whether emails are queued and sent.
     *
     * @return true when mail is enabled and a host is configured
     * @author Claude Code
     */
    public boolean isEnabled() {
        return enabled;
    }

    private static void requireAddress(String property, String value, boolean required) {
        if (value == null || value.isBlank()) {
            if (required) {
                throw new IllegalStateException(property + " must be set when app.mail.enabled=true");
            }
            return;
        }
        try {
            new InternetAddress(value.trim(), true).validate();
        } catch (AddressException e) {
            // value deliberately not shown
            throw new IllegalStateException(property + " is not a valid email address");
        }
    }
}
