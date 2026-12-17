package com.orivo.OS.dto.event;

import com.orivo.OS.entity.enums.NotificationType;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One business event that produces notifications (SD-epic-5 §3, §4.1). Published by a producer service inside its
 * transaction and dispatched by {@code NotificationDispatchListener} after the commit. Carries ids and captured
 * values only (no entities: nothing is lazily loaded after the commit). Build it with
 * {@link com.orivo.OS.service.NotificationEvents}.
 *
 * @param eventId     unique id of this event, created once when the event is built
 * @param types       the notification types the event produces (customer and/or admin variant); never empty
 * @param projectId   the project the event is about; may be null
 * @param invoiceId   the invoice the event is about; may be null
 * @param actorUserId the user who caused the event; excluded from admin recipients; may be null (e.g. webhook)
 * @param dedupScope  the per-event part of the dedup key: the key of a recipient's row is {@code TYPE:dedupScope}
 *                    (natural key such as the invoice or project id, or the {@code eventId})
 * @param params      the type parameters as plain strings (SD §3); immutable, never null
 * @param occurredAt  when the event happened
 * @param inAppOnly   true when the event must never produce an email, whatever the type and preferences say
 *                    (SD-epic-4 §8: CR deposit invoice events/reminders)
 * @author Claude Code
 */
public record NotificationEvent(
        UUID eventId,
        List<NotificationType> types,
        UUID projectId,
        UUID invoiceId,
        UUID actorUserId,
        String dedupScope,
        Map<String, String> params,
        Instant occurredAt,
        boolean inAppOnly) {

    /**
     * Normalises the collections to immutable copies.
     */
    public NotificationEvent {
        types = types == null ? List.of() : List.copyOf(types);
        params = params == null ? Map.of() : Map.copyOf(params);
    }

    /**
     * Creates an event that may also be emailed ({@code inAppOnly = false}); the constructor used before epic-4.
     *
     * @param eventId     unique id of this event
     * @param types       the notification types
     * @param projectId   the project, may be null
     * @param invoiceId   the invoice, may be null
     * @param actorUserId the actor, may be null
     * @param dedupScope  the per-event part of the dedup key
     * @param params      the type parameters
     * @param occurredAt  when the event happened
     */
    public NotificationEvent(UUID eventId, List<NotificationType> types, UUID projectId, UUID invoiceId,
                             UUID actorUserId, String dedupScope, Map<String, String> params, Instant occurredAt) {
        this(eventId, types, projectId, invoiceId, actorUserId, dedupScope, params, occurredAt, false);
    }

    /**
     * Returns the dedup key of the given type for this event.
     *
     * @param type one of {@link #types()}
     * @return {@code TYPE:dedupScope}
     */
    public String dedupKey(NotificationType type) {
        return type.name() + ":" + dedupScope;
    }
}
