package com.orivo.OS.service;

/**
 * Delivers one notification type to one recipient in its own transaction (SD-epic-5 §4.1, §7), so one failing
 * recipient never affects the others or the producer.
 *
 * @author Claude Code
 */
public interface RecipientDeliveryTx {

    /**
     * Applies preferences and dedup, then writes the in-app row (the email channel is added by US-51). A concurrent
     * duplicate surfaces as {@link org.springframework.dao.DataIntegrityViolationException} (unique
     * {@code ux_notifications_user_dedup}); the caller treats it as a duplicate.
     *
     * @param delivery the delivery
     * @return what happened
     */
    DeliveryOutcome deliver(NotificationDelivery delivery);
}
