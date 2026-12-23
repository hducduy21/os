package com.orivo.OS.entity.enums;

import java.util.List;

/**
 * Event type of a notification (SD-epic-5 §3). Stored by name in {@code notifications.event_type} and exposed as
 * {@code NotificationResponse.type}. Each value carries its metadata (audience, preference category, kind, link
 * target, parameter keys) so services never switch on the type.
 *
 * @author Claude Code
 */
public enum NotificationType {

    /** C1: price estimated (or re-estimated) by Orivo, awaiting the customer's decision. */
    PRICE_ESTIMATED(NotificationAudience.OWNER, NotificationCategory.STAGE_CHANGES, NotificationKind.GENERAL,
            NotificationLinkTarget.CUSTOMER_PROJECT, List.of("amount", "currency", "developmentDays", "revision")),
    /** US-137: rate per story point sent (or revised) by Orivo, awaiting the customer's decision. */
    POINT_RATE_PROPOSED(NotificationAudience.OWNER, NotificationCategory.STAGE_CHANGES, NotificationKind.GENERAL,
            NotificationLinkTarget.CUSTOMER_PROJECT, List.of("amount", "currency", "revision")),
    /** C2: contract generated; the customer reviews it and submits the signer information. */
    CONTRACT_READY(NotificationAudience.OWNER, NotificationCategory.STAGE_CHANGES, NotificationKind.GENERAL,
            NotificationLinkTarget.CUSTOMER_PROJECT, List.of("contractNumber")),
    /** C3: contract signed by both parties, project moved to BUILD. */
    CONTRACT_SIGNED(NotificationAudience.OWNER, NotificationCategory.STAGE_CHANGES, NotificationKind.BUILD,
            NotificationLinkTarget.CUSTOMER_PROJECT, List.of("contractNumber")),
    /** C4: project advanced to HANDOVER. */
    STAGE_ADVANCED(NotificationAudience.OWNER, NotificationCategory.STAGE_CHANGES, NotificationKind.BUILD,
            NotificationLinkTarget.CUSTOMER_PROJECT, List.of("stage")),
    /** C4: project completed, paused, resumed (status ACTIVE) or cancelled; {@code reason} is absent for COMPLETED. */
    PROJECT_STATUS_CHANGED(NotificationAudience.OWNER, NotificationCategory.STAGE_CHANGES, NotificationKind.GENERAL,
            NotificationLinkTarget.CUSTOMER_PROJECT, List.of("status", "reason")),
    /** C5: invoice issued to the customer. */
    INVOICE_CREATED(NotificationAudience.OWNER, NotificationCategory.PAYMENT_RECEIPTS, NotificationKind.PAYMENT,
            NotificationLinkTarget.CUSTOMER_PAYMENTS,
            List.of("invoiceNumber", "invoiceKind", "amount", "currency", "dueDate")),
    /** C6: payment received for an invoice. */
    PAYMENT_RECEIVED(NotificationAudience.OWNER, NotificationCategory.PAYMENT_RECEIPTS, NotificationKind.PAYMENT,
            NotificationLinkTarget.CUSTOMER_PAYMENTS, List.of("invoiceNumber", "amount", "currency")),
    /** C7: invoice due within 3 days. */
    INVOICE_DUE_SOON(NotificationAudience.OWNER, NotificationCategory.PAYMENT_RECEIPTS, NotificationKind.PAYMENT,
            NotificationLinkTarget.CUSTOMER_PAYMENTS,
            List.of("invoiceNumber", "amount", "currency", "dueDate", "daysLeft")),
    /** C7: invoice overdue (1, 3 or 7 days). */
    INVOICE_OVERDUE(NotificationAudience.OWNER, NotificationCategory.PAYMENT_RECEIPTS, NotificationKind.PAYMENT,
            NotificationLinkTarget.CUSTOMER_PAYMENTS,
            List.of("invoiceNumber", "amount", "currency", "dueDate", "daysOverdue")),
    /** US-133: an admin did not receive the reported SWIFT transfer. In-app and email, also for a CR invoice. */
    TRANSFER_NOT_RECEIVED(NotificationAudience.OWNER, NotificationCategory.PAYMENT_RECEIPTS, NotificationKind.PAYMENT,
            NotificationLinkTarget.CUSTOMER_PAYMENTS, List.of("invoiceNumber", "amount", "currency", "reason")),
    /** US-140: an admin voided an unpaid period invoice; the reason is for the customer. */
    INVOICE_VOIDED(NotificationAudience.OWNER, NotificationCategory.PAYMENT_RECEIPTS, NotificationKind.PAYMENT,
            NotificationLinkTarget.CUSTOMER_PAYMENTS, List.of("invoiceNumber", "amount", "currency", "reason")),
    /** A1: new project submitted by a customer. */
    ADMIN_PROJECT_CREATED(NotificationAudience.ADMINS, NotificationCategory.STAGE_CHANGES, NotificationKind.GENERAL,
            NotificationLinkTarget.ADMIN_PROJECT, List.of()),
    /** A2: customer confirmed the price. */
    ADMIN_PRICE_CONFIRMED(NotificationAudience.ADMINS, NotificationCategory.STAGE_CHANGES, NotificationKind.GENERAL,
            NotificationLinkTarget.ADMIN_PROJECT, List.of("amount", "currency")),
    /** A2: customer asked for a re-estimate. */
    ADMIN_RE_ESTIMATE_REQUESTED(NotificationAudience.ADMINS, NotificationCategory.STAGE_CHANGES,
            NotificationKind.GENERAL, NotificationLinkTarget.ADMIN_PROJECT, List.of("amount", "currency")),
    /** US-137: customer confirmed the rate per story point. */
    ADMIN_POINT_RATE_CONFIRMED(NotificationAudience.ADMINS, NotificationCategory.STAGE_CHANGES,
            NotificationKind.GENERAL, NotificationLinkTarget.ADMIN_PROJECT, List.of("amount", "currency")),
    /** US-137: customer asked for another rate per story point. */
    ADMIN_POINT_RATE_RE_ESTIMATE_REQUESTED(NotificationAudience.ADMINS, NotificationCategory.STAGE_CHANGES,
            NotificationKind.GENERAL, NotificationLinkTarget.ADMIN_PROJECT, List.of("amount", "currency")),
    /** US-116: signer information submitted or changed; admins verify the identity before the customer can sign. */
    ADMIN_IDENTITY_VERIFICATION_REQUIRED(NotificationAudience.ADMINS, NotificationCategory.STAGE_CHANGES,
            NotificationKind.GENERAL, NotificationLinkTarget.ADMIN_PROJECT, List.of("contractNumber")),
    /** US-116: an admin verified the identity; the owner can sign the contract. */
    IDENTITY_VERIFIED(NotificationAudience.OWNER, NotificationCategory.STAGE_CHANGES, NotificationKind.GENERAL,
            NotificationLinkTarget.CUSTOMER_PROJECT, List.of("contractNumber")),
    /**
     * US-118: a document waiting for the owner's signature at the release of the verify-first order. Contract: the owner
     * confirms the signer information again; appendix ({@code crCode}, {@code changeRequestId}): it was generated again.
     * In-app and email, also for an appendix.
     */
    SIGNING_PROCESS_CHANGED(NotificationAudience.OWNER, NotificationCategory.STAGE_CHANGES, NotificationKind.GENERAL,
            NotificationLinkTarget.CUSTOMER_PROJECT, List.of("contractNumber", "crCode", "changeRequestId")),
    /** A3: customer signed the contract. */
    ADMIN_CUSTOMER_SIGNED(NotificationAudience.ADMINS, NotificationCategory.STAGE_CHANGES, NotificationKind.GENERAL,
            NotificationLinkTarget.ADMIN_PROJECT, List.of("contractNumber")),
    /** A4: payment received (admins except the confirming admin). */
    ADMIN_PAYMENT_RECEIVED(NotificationAudience.ADMINS, NotificationCategory.PAYMENT_RECEIPTS,
            NotificationKind.PAYMENT, NotificationLinkTarget.ADMIN_PAYMENTS,
            List.of("invoiceNumber", "amount", "currency")),
    /** US-125: a PayOS payment arrived for a cancelled or voided invoice; the refund is manual. */
    ADMIN_PAYMENT_AFTER_CANCEL(NotificationAudience.ADMINS, NotificationCategory.PAYMENT_RECEIPTS,
            NotificationKind.PAYMENT, NotificationLinkTarget.ADMIN_PAYMENTS,
            List.of("invoiceNumber", "amount", "currency")),
    /**
     * US-132: a customer reported a SWIFT transfer; an admin checks the bank account. In-app and email, also for a
     * Change Request invoice.
     */
    ADMIN_TRANSFER_REPORTED(NotificationAudience.ADMINS, NotificationCategory.PAYMENT_RECEIPTS,
            NotificationKind.PAYMENT, NotificationLinkTarget.ADMIN_PAYMENTS,
            List.of("customerName", "projectName", "invoiceNumber", "amount", "currency", "paymentAmount",
                    "paymentCurrency")),
    /** Epic-4 (US-24): a customer created a Change Request. In-app only (no email). */
    ADMIN_CR_CREATED(NotificationAudience.ADMINS, NotificationCategory.STAGE_CHANGES, NotificationKind.GENERAL,
            NotificationLinkTarget.ADMIN_CHANGE_REQUEST, List.of("crCode", "changeRequestId"), false),
    /** Epic-4 (US-25): an admin rejected the owner's Change Request. In-app only (no email). */
    CR_REJECTED(NotificationAudience.OWNER, NotificationCategory.STAGE_CHANGES, NotificationKind.GENERAL,
            NotificationLinkTarget.CUSTOMER_CHANGE_REQUEST, List.of("crCode", "changeRequestId"), false),
    /** Epic-4 (US-26): an admin sent or re-sent the price of the owner's Change Request. In-app only (no email). */
    CR_PRICE_ESTIMATED(NotificationAudience.OWNER, NotificationCategory.STAGE_CHANGES, NotificationKind.GENERAL,
            NotificationLinkTarget.CUSTOMER_CHANGE_REQUEST,
            List.of("crCode", "changeRequestId", "amount", "deposit", "currency", "revision"), false),
    /** Epic-4 (US-27): the CR appendix was generated; Orivo verifies the identity before the owner signs. In-app only. */
    CR_APPENDIX_READY(NotificationAudience.OWNER, NotificationCategory.STAGE_CHANGES, NotificationKind.GENERAL,
            NotificationLinkTarget.CUSTOMER_CHANGE_REQUEST, List.of("crCode", "changeRequestId"), false),
    /** Epic-4 (US-117): a CR appendix waits for the identity verification. In-app only (no email). */
    ADMIN_CR_VERIFICATION_REQUIRED(NotificationAudience.ADMINS, NotificationCategory.STAGE_CHANGES,
            NotificationKind.GENERAL, NotificationLinkTarget.ADMIN_CHANGE_REQUEST,
            List.of("crCode", "changeRequestId"), false),
    /** Epic-4 (US-117): an admin verified the identity; the owner can sign the CR appendix. In-app only (no email). */
    CR_IDENTITY_VERIFIED(NotificationAudience.OWNER, NotificationCategory.STAGE_CHANGES, NotificationKind.GENERAL,
            NotificationLinkTarget.CUSTOMER_CHANGE_REQUEST, List.of("crCode", "changeRequestId"), false),
    /** Epic-4 (US-28): the owner signed the CR appendix; Orivo signs next. In-app only (no email). */
    ADMIN_CR_CUSTOMER_SIGNED(NotificationAudience.ADMINS, NotificationCategory.STAGE_CHANGES,
            NotificationKind.GENERAL, NotificationLinkTarget.ADMIN_CHANGE_REQUEST,
            List.of("crCode", "changeRequestId"), false),
    /** Epic-4 (US-65): an admin moved the owner's Change Request to handover. In-app only (no email). */
    CR_HANDOVER(NotificationAudience.OWNER, NotificationCategory.STAGE_CHANGES, NotificationKind.GENERAL,
            NotificationLinkTarget.CUSTOMER_CHANGE_REQUEST, List.of("crCode", "changeRequestId"), false),
    /** Epic-4 (US-65): an admin marked the owner's Change Request completed. In-app only (no email). */
    CR_COMPLETED(NotificationAudience.OWNER, NotificationCategory.STAGE_CHANGES, NotificationKind.GENERAL,
            NotificationLinkTarget.CUSTOMER_CHANGE_REQUEST, List.of("crCode", "changeRequestId"), false),
    /** Epic-4 (US-65): an admin cancelled the owner's Change Request after signing. In-app only (no email). */
    CR_CANCELLED(NotificationAudience.OWNER, NotificationCategory.STAGE_CHANGES, NotificationKind.GENERAL,
            NotificationLinkTarget.CUSTOMER_CHANGE_REQUEST, List.of("crCode", "changeRequestId"), false),
    /** Epic-10 (US-107): a visitor sent a project request from the website. In-app only, no contact data. */
    ADMIN_LEAD_CREATED(NotificationAudience.ADMINS, NotificationCategory.STAGE_CHANGES, NotificationKind.GENERAL,
            NotificationLinkTarget.ADMIN_LEAD, List.of("leadId", "projectType"), false),
    /** Epic-10 (US-105): a customer activated a shared project; replaces ADMIN_PROJECT_CREATED. In-app only. */
    ADMIN_LEAD_CLAIMED(NotificationAudience.ADMINS, NotificationCategory.STAGE_CHANGES, NotificationKind.GENERAL,
            NotificationLinkTarget.ADMIN_PROJECT, List.of("leadId"), false);

    private final NotificationAudience audience;
    private final NotificationCategory category;
    private final NotificationKind kind;
    private final NotificationLinkTarget linkTarget;
    private final List<String> paramKeys;
    private final boolean emailEnabled;

    NotificationType(NotificationAudience audience, NotificationCategory category, NotificationKind kind,
                     NotificationLinkTarget linkTarget, List<String> paramKeys) {
        this(audience, category, kind, linkTarget, paramKeys, true);
    }

    NotificationType(NotificationAudience audience, NotificationCategory category, NotificationKind kind,
                     NotificationLinkTarget linkTarget, List<String> paramKeys, boolean emailEnabled) {
        this.audience = audience;
        this.category = category;
        this.kind = kind;
        this.linkTarget = linkTarget;
        this.paramKeys = paramKeys;
        this.emailEnabled = emailEnabled;
    }

    /**
     * Whether this type may produce an email (SD-epic-4 §8). False for the Change Request types, which are in-app
     * only whatever the recipient's email toggles say.
     *
     * @return true when the email channel is allowed for this type
     */
    public boolean emailEnabled() {
        return emailEnabled;
    }

    /**
     * Returns who receives this type.
     *
     * @return the audience
     */
    public NotificationAudience audience() {
        return audience;
    }

    /**
     * Returns the preference category (toggle pair) consulted for this type.
     *
     * @return the category
     */
    public NotificationCategory category() {
        return category;
    }

    /**
     * Returns the legacy {@link NotificationKind} stored with the row.
     *
     * @return the kind
     */
    public NotificationKind kind() {
        return kind;
    }

    /**
     * Returns where the client navigates when the notification is opened.
     *
     * @return the link target
     */
    public NotificationLinkTarget linkTarget() {
        return linkTarget;
    }

    /**
     * Returns the parameter keys carried in {@code params} for this type (immutable, may be empty).
     *
     * @return the parameter keys
     */
    public List<String> paramKeys() {
        return paramKeys;
    }

    /**
     * Whether this type is addressed to admins.
     *
     * @return true for the {@code ADMIN_*} types
     */
    public boolean isAdminType() {
        return audience == NotificationAudience.ADMINS;
    }
}
