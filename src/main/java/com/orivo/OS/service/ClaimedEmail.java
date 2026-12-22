package com.orivo.OS.service;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Snapshot of an outbox row claimed by the worker (SD-epic-5 §4.2): plain values, safe to use after the claim
 * transaction. {@code toString} is overridden so the address and content never reach a log.
 *
 * @param id               the outbox row id
 * @param recipientUserId  the recipient user id; null for a project lead email
 * @param notificationType the {@code NotificationType} name
 * @param invoiceId        the related invoice, or null
 * @param projectId        the related project, or null
 * @param toEmail          the recipient address
 * @param subject          the subject
 * @param bodyText         the plain-text part
 * @param bodyHtml         the HTML part
 * @param attempts         the attempt counter of this claim (1 = first attempt)
 * @param chatChannelId    the chat channel of a {@code CHAT_UNREAD_MESSAGES} email (US-58), else null
 * @param createdAt        when the row was queued (UTC wall time); null when unknown
 * @param projectLeadId    the project lead of an invite email (US-104; then recipientUserId is null), else null
 * @author Claude Code
 */
public record ClaimedEmail(UUID id, UUID recipientUserId, String notificationType, UUID invoiceId, UUID projectId,
                           String toEmail, String subject, String bodyText, String bodyHtml, int attempts,
                           UUID chatChannelId, LocalDateTime createdAt, UUID projectLeadId) {

    /**
     * Snapshot of an email to a user account (no project lead).
     *
     * @param id               the outbox row id
     * @param recipientUserId  the recipient user id
     * @param notificationType the type name
     * @param invoiceId        the related invoice, or null
     * @param projectId        the related project, or null
     * @param toEmail          the recipient address
     * @param subject          the subject
     * @param bodyText         the plain-text part
     * @param bodyHtml         the HTML part
     * @param attempts         the attempt counter of this claim
     * @param chatChannelId    the chat channel, or null
     * @param createdAt        when the row was queued, or null
     */
    public ClaimedEmail(UUID id, UUID recipientUserId, String notificationType, UUID invoiceId, UUID projectId,
                        String toEmail, String subject, String bodyText, String bodyHtml, int attempts,
                        UUID chatChannelId, LocalDateTime createdAt) {
        this(id, recipientUserId, notificationType, invoiceId, projectId, toEmail, subject, bodyText, bodyHtml,
                attempts, chatChannelId, createdAt, null);
    }

    /**
     * Snapshot without chat fields (every type except {@code CHAT_UNREAD_MESSAGES}).
     *
     * @param id               the outbox row id
     * @param recipientUserId  the recipient user id
     * @param notificationType the type name
     * @param invoiceId        the related invoice, or null
     * @param projectId        the related project, or null
     * @param toEmail          the recipient address
     * @param subject          the subject
     * @param bodyText         the plain-text part
     * @param bodyHtml         the HTML part
     * @param attempts         the attempt counter of this claim
     */
    public ClaimedEmail(UUID id, UUID recipientUserId, String notificationType, UUID invoiceId, UUID projectId,
                        String toEmail, String subject, String bodyText, String bodyHtml, int attempts) {
        this(id, recipientUserId, notificationType, invoiceId, projectId, toEmail, subject, bodyText, bodyHtml,
                attempts, null, null, null);
    }

    /**
     * Copy with other bodies.
     *
     * @param newText the plain-text part
     * @param newHtml the HTML part
     * @return the copy
     */
    public ClaimedEmail withBodies(String newText, String newHtml) {
        return new ClaimedEmail(id, recipientUserId, notificationType, invoiceId, projectId, toEmail, subject,
                newText, newHtml, attempts, chatChannelId, createdAt, projectLeadId);
    }

    /**
     * Returns ids and type only.
     *
     * @return a log-safe description
     */
    @Override
    public String toString() {
        return "ClaimedEmail[id=" + id + ", type=" + notificationType + ", user=" + recipientUserId
                + ", lead=" + projectLeadId + ", attempts=" + attempts + "]";
    }
}
