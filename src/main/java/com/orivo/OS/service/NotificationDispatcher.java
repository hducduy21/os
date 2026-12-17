package com.orivo.OS.service;

import com.orivo.OS.dto.event.NotificationEvent;

/**
 * Fans a committed {@link NotificationEvent} out to its recipients (SD-epic-5 §4.1).
 *
 * @author Claude Code
 */
public interface NotificationDispatcher {

    /**
     * Resolves the recipients of every type of the event and delivers to each one in its own transaction. One
     * failing recipient never stops the others; nothing is rethrown for a single delivery.
     *
     * @param event the committed event
     */
    void dispatch(NotificationEvent event);
}
