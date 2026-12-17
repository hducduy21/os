package com.orivo.OS.service;

import java.util.UUID;

/**
 * Snapshot of an outbox row claimed by the worker (SD-epic-5 §4.2): plain values, safe to use after the claim
 * transaction. {@code toString} is overridden so the address and content never reach a log.
 *
 * @param id               the outbox row id
 * @param recipientUserId  the recipient user id
 * @param notificationType the {@code NotificationType} name
 * @param invoiceId        the related invoice, or null
 * @param projectId        the related project, or null
 * @param toEmail          the recipient address
 * @param subject          the subject
 * @param bodyText         the plain-text part
 * @param bodyHtml         the HTML part
 * @param attempts         the attempt counter of this claim (1 = first attempt)
 * @author Claude Code
 */
public record ClaimedEmail(UUID id, UUID recipientUserId, String notificationType, UUID invoiceId, UUID projectId,
                           String toEmail, String subject, String bodyText, String bodyHtml, int attempts) {

    /**
     * Returns ids and type only.
     *
     * @return a log-safe description
     */
    @Override
    public String toString() {
        return "ClaimedEmail[id=" + id + ", type=" + notificationType + ", user=" + recipientUserId
                + ", attempts=" + attempts + "]";
    }
}
