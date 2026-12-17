package com.orivo.OS.service.impl;

import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.service.NotificationDispatcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Dispatches {@link NotificationEvent}s synchronously after the publishing transaction commits (SD-epic-5 §4.1,
 * §11.1): a rolled-back business transaction never delivers; an event published outside a transaction is handled
 * immediately. Never rethrows: the business call has already succeeded.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationDispatchListener {

    private final NotificationDispatcher dispatcher;

    /**
     * Dispatches the event; every failure is logged (event type and id only) and swallowed.
     *
     * @param event the committed event
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onNotificationEvent(NotificationEvent event) {
        log.info("onNotificationEvent - start: event={} types={}", event.eventId(), event.types());
        try {
            dispatcher.dispatch(event);
        } catch (RuntimeException e) {
            log.error("onNotificationEvent - dispatch failed: event={} types={}", event.eventId(), event.types(), e);
        }
        log.info("onNotificationEvent - end: event={}", event.eventId());
    }
}
