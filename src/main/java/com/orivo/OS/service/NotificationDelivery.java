package com.orivo.OS.service;

import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.entity.enums.NotificationType;

/**
 * One unit of delivery: one type of an event to one recipient (SD-epic-5 §4.1).
 *
 * @param event     the business event
 * @param type      the notification type (one of {@code event.types()})
 * @param recipient the recipient
 * @param subject   the project snapshot
 * @author Claude Code
 */
public record NotificationDelivery(NotificationEvent event, NotificationType type, NotificationRecipient recipient,
                                   NotificationSubject subject) {

    /**
     * Returns the dedup key of this delivery.
     *
     * @return {@code TYPE:dedupScope}
     */
    public String dedupKey() {
        return event.dedupKey(type);
    }
}
