package com.orivo.OS.service.impl;

import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.service.DeliveryOutcome;
import com.orivo.OS.service.NotificationDelivery;
import com.orivo.OS.service.NotificationDispatcher;
import com.orivo.OS.service.NotificationRecipient;
import com.orivo.OS.service.NotificationSubject;
import com.orivo.OS.service.NotificationSubjectLoader;
import com.orivo.OS.service.RecipientDeliveryTx;
import com.orivo.OS.service.RecipientResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Default {@link NotificationDispatcher} (SD-epic-5 §4.1): no transaction of its own; the project snapshot, the
 * recipients and each delivery run in separate {@code REQUIRES_NEW} transactions. A unique violation on the dedup
 * index is a duplicate (debug); any other failure of one recipient is logged and the next recipient is served.
 * Logs carry ids and types only.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationDispatcherImpl implements NotificationDispatcher {

    private final NotificationSubjectLoader subjectLoader;
    private final RecipientResolver recipientResolver;
    private final RecipientDeliveryTx deliveryTx;

    /**
     * {@inheritDoc}
     */
    @Override
    public void dispatch(NotificationEvent event) {
        log.info("dispatch - start: event={} types={}", event.eventId(), event.types());
        NotificationSubject subject = subjectLoader.load(event);
        int created = 0;
        for (NotificationType type : event.types()) {
            List<NotificationRecipient> recipients = recipientResolver.resolve(type, subject, event.actorUserId());
            for (NotificationRecipient recipient : recipients) {
                if (deliverSafely(new NotificationDelivery(event, type, recipient, subject))) {
                    created++;
                }
            }
        }
        log.info("dispatch - end: event={} created={}", event.eventId(), created);
    }

    private boolean deliverSafely(NotificationDelivery delivery) {
        try {
            return deliveryTx.deliver(delivery) == DeliveryOutcome.CREATED;
        } catch (DataIntegrityViolationException e) {
            log.debug("deliverSafely - duplicate: event={} type={} user={}", delivery.event().eventId(),
                    delivery.type(), delivery.recipient().userId());
        } catch (RuntimeException e) {
            log.error("deliverSafely - failed: event={} type={} user={}", delivery.event().eventId(),
                    delivery.type(), delivery.recipient().userId(), e);
        }
        return false;
    }
}
