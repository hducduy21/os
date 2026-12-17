package com.orivo.OS.service;

import com.orivo.OS.entity.enums.BudgetCurrency;

import java.util.UUID;

/**
 * Read-only snapshot of the project a {@link com.orivo.OS.dto.event.NotificationEvent} refers to, loaded once per
 * dispatch (SD-epic-5 §4.1). Every field may be null when the event has no project or the project is gone.
 *
 * @param projectId   the project id
 * @param projectCode the project code ({@code ORV-yyyy-nnnn})
 * @param projectName the project name
 * @param currency    the effective project currency (never null when a project was found)
 * @param owner       the project owner (customer)
 * @author Claude Code
 */
public record NotificationSubject(UUID projectId, String projectCode, String projectName, BudgetCurrency currency,
                                  NotificationRecipient owner) {

    /** Subject of an event without a (known) project. */
    public static final NotificationSubject EMPTY = new NotificationSubject(null, null, null, null, null);

    /**
     * Returns the owner's display name.
     *
     * @return the owner's full name, or null
     */
    public String customerName() {
        return owner == null ? null : owner.fullName();
    }
}
