package com.orivo.OS.service;

import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.ProjectStage;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.entity.enums.ReminderStage;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Static factory of {@link NotificationEvent}s, one method per business event (SD-epic-5 §3, §7). Producers call
 * {@code eventPublisher.publishEvent(NotificationEvents.x(...))} inside their transaction after the business write;
 * values are captured here so the dispatcher never touches the producer's entities after the commit. Params never
 * contain ID numbers, signatures, tokens or storage keys.
 *
 * @author Claude Code
 */
public final class NotificationEvents {

    static final String P_AMOUNT = "amount";
    static final String P_CURRENCY = "currency";
    static final String P_INVOICE_NUMBER = "invoiceNumber";
    static final String P_CONTRACT_NUMBER = "contractNumber";
    static final String P_DEVELOPMENT_DAYS = "developmentDays";
    static final String P_REVISION = "revision";
    static final String P_STAGE = "stage";
    static final String P_STATUS = "status";
    static final String P_REASON = "reason";
    static final String P_INVOICE_KIND = "invoiceKind";
    static final String P_DUE_DATE = "dueDate";
    static final String P_DAYS_LEFT = "daysLeft";
    static final String P_DAYS_OVERDUE = "daysOverdue";
    static final String P_CR_CODE = "crCode";
    static final String P_CHANGE_REQUEST_ID = "changeRequestId";
    static final String P_DEPOSIT = "deposit";
    static final String P_LEAD_ID = "leadId";
    static final String P_PROJECT_TYPE = "projectType";
    static final String P_CUSTOMER_NAME = "customerName";
    static final String P_PROJECT_NAME = "projectName";
    static final String P_PAYMENT_AMOUNT = "paymentAmount";
    static final String P_PAYMENT_CURRENCY = "paymentCurrency";

    private NotificationEvents() {
    }

    /**
     * Epic-10 {@code ADMIN_LEAD_CREATED}: a visitor sent a project request from the website (US-107). In-app only, no
     * project and no contact data. Dedup per lead.
     *
     * @param lead the saved lead
     * @return the event
     */
    public static NotificationEvent leadCreated(ProjectLead lead) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put(P_LEAD_ID, String.valueOf(lead.getId()));
        params.put(P_PROJECT_TYPE, lead.getType().name());
        return event(List.of(NotificationType.ADMIN_LEAD_CREATED), null, null, null, String.valueOf(lead.getId()),
                params);
    }

    /**
     * Epic-10 {@code ADMIN_LEAD_CLAIMED}: a customer activated a shared project (US-105); published instead of
     * {@link #projectCreated}. In-app only, no contact data. Dedup per lead.
     *
     * @param lead       the claimed lead
     * @param project    the new project
     * @param customerId the claiming customer (actor)
     * @return the event
     */
    public static NotificationEvent leadClaimed(ProjectLead lead, Project project, UUID customerId) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put(P_LEAD_ID, String.valueOf(lead.getId()));
        return event(List.of(NotificationType.ADMIN_LEAD_CLAIMED), project.getId(), null, customerId,
                String.valueOf(lead.getId()), params);
    }

    /**
     * C6 {@code PAYMENT_RECEIVED} + A4 {@code ADMIN_PAYMENT_RECEIVED}: an invoice was paid (admin confirmation or
     * PayOS webhook). The owner and every ACTIVE admin except the acting admin are notified. Dedup per invoice, so a
     * repeated webhook never notifies twice. In-app only for a Change Request invoice (US-30).
     *
     * @param invoice      the paid invoice
     * @param project      the invoice's project
     * @param actorAdminId the admin who confirmed the payment (excluded from admin recipients); null for the webhook
     * @return the event
     */
    public static NotificationEvent paymentReceived(Invoice invoice, Project project, UUID actorAdminId) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put(P_INVOICE_NUMBER, invoice.getInvoiceNumber());
        putMoney(params, invoice.getAmount(), project);
        return event(List.of(NotificationType.PAYMENT_RECEIVED, NotificationType.ADMIN_PAYMENT_RECEIVED),
                project.getId(), invoice.getId(), actorAdminId, String.valueOf(invoice.getId()), params,
                isChangeRequestInvoice(invoice));
    }

    /**
     * {@code ADMIN_PAYMENT_AFTER_CANCEL} (US-125): a PayOS payment arrived for a cancelled invoice, or an admin
     * confirmed its reported transfer (US-134); a manual refund is needed. No actor, so the confirming admin is
     * alerted too. Published instead of {@link #paymentReceived}, so the customer gets no "payment received". All ACTIVE
     * admins, in-app and email, also for a Change Request invoice. Dedup per invoice.
     *
     * @param invoice the invoice, now PAID
     * @param project the cancelled project
     * @return the event
     */
    public static NotificationEvent paymentAfterCancel(Invoice invoice, Project project) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put(P_INVOICE_NUMBER, invoice.getInvoiceNumber());
        putMoney(params, invoice.getAmount(), project);
        return event(List.of(NotificationType.ADMIN_PAYMENT_AFTER_CANCEL), project.getId(), invoice.getId(), null,
                String.valueOf(invoice.getId()), params);
    }

    /**
     * {@code ADMIN_TRANSFER_REPORTED} (US-132): the customer reported a SWIFT transfer. All ACTIVE admins, in-app and
     * email, also for a Change Request invoice because money waits on them. Dedup per claim: an invoice can be
     * returned and claimed again.
     *
     * @param invoice    the waiting invoice, carrying the claim
     * @param project    the project
     * @param customerId the reporting customer (actor)
     * @return the event
     */
    public static NotificationEvent transferReported(Invoice invoice, Project project, UUID customerId) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put(P_CUSTOMER_NAME, project.getCustomer().getFullName());
        params.put(P_PROJECT_NAME, project.getName());
        params.put(P_INVOICE_NUMBER, invoice.getInvoiceNumber());
        putMoney(params, invoice.getAmount(), project);
        params.put(P_PAYMENT_AMOUNT, invoice.getPaymentAmount().toPlainString());
        params.put(P_PAYMENT_CURRENCY, invoice.getPaymentCurrency().name());
        return event(List.of(NotificationType.ADMIN_TRANSFER_REPORTED), project.getId(), invoice.getId(), customerId,
                claimScope(invoice), params);
    }

    /**
     * {@code TRANSFER_NOT_RECEIVED} (US-133): an admin returned the reported transfer. Owner, in-app and email, also for
     * a Change Request invoice. Dedup per claim, so call it before the claim is cleared.
     *
     * @param invoice      the invoice, still carrying the claim
     * @param project      the project
     * @param reason       the customer-visible reason
     * @param actorAdminId the acting admin
     * @return the event
     */
    public static NotificationEvent transferNotReceived(Invoice invoice, Project project, String reason,
                                                        UUID actorAdminId) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put(P_INVOICE_NUMBER, invoice.getInvoiceNumber());
        putMoney(params, invoice.getAmount(), project);
        params.put(P_REASON, reason);
        return event(List.of(NotificationType.TRANSFER_NOT_RECEIVED), project.getId(), invoice.getId(), actorAdminId,
                claimScope(invoice), params);
    }

    /**
     * {@code INVOICE_VOIDED} (US-140): an admin voided an unpaid period invoice. Owner, in-app and email. Dedup per
     * invoice, because a voided invoice is never open again.
     *
     * @param invoice      the voided invoice
     * @param project      the invoice's project
     * @param reason       the reason, shown to the owner
     * @param actorAdminId the acting admin
     * @return the event
     */
    public static NotificationEvent invoiceVoided(Invoice invoice, Project project, String reason, UUID actorAdminId) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put(P_INVOICE_NUMBER, invoice.getInvoiceNumber());
        putMoney(params, invoice.getAmount(), project);
        params.put(P_REASON, reason);
        return event(List.of(NotificationType.INVOICE_VOIDED), project.getId(), invoice.getId(), actorAdminId,
                String.valueOf(invoice.getId()), params);
    }

    private static String claimScope(Invoice invoice) {
        return invoice.getId() + ":" + invoice.getTransferReportedAt();
    }

    /**
     * C1 {@code PRICE_ESTIMATED}: an admin set or revised the price; it waits for the customer's confirmation.
     * Dedup per event (every estimate is a new fact).
     *
     * @param project         the project, already carrying the new price
     * @param price           the estimated price
     * @param developmentDays the estimated development days
     * @param revision        true when a previous price was replaced
     * @param actorAdminId    the admin who set the price
     * @return the event
     */
    public static NotificationEvent priceEstimated(Project project, BigDecimal price, int developmentDays,
                                                   boolean revision, UUID actorAdminId) {
        Map<String, String> params = new LinkedHashMap<>();
        putMoney(params, price, project);
        params.put(P_DEVELOPMENT_DAYS, String.valueOf(developmentDays));
        params.put(P_REVISION, String.valueOf(revision));
        return eventScopedById(List.of(NotificationType.PRICE_ESTIMATED), project.getId(), null, actorAdminId,
                params);
    }

    /**
     * {@code POINT_RATE_PROPOSED} (US-137): an admin set or revised the rate per story point; it waits for the
     * customer's confirmation. Dedup per event.
     *
     * @param project      the project, already carrying the new rate
     * @param revision     true when a previous rate was replaced
     * @param actorAdminId the admin who set the rate
     * @return the event
     */
    public static NotificationEvent pointRateProposed(Project project, boolean revision, UUID actorAdminId) {
        Map<String, String> params = new LinkedHashMap<>();
        putMoney(params, project.getPointRate(), project);
        params.put(P_REVISION, String.valueOf(revision));
        return eventScopedById(List.of(NotificationType.POINT_RATE_PROPOSED), project.getId(), null, actorAdminId,
                params);
    }

    /**
     * {@code ADMIN_POINT_RATE_CONFIRMED} / {@code ADMIN_POINT_RATE_RE_ESTIMATE_REQUESTED} (US-137): the customer
     * answered the rate per story point; ACTIVE admins are notified. Dedup per event.
     *
     * @param project    the project
     * @param confirmed  true for a confirmation, false for a re-estimate request
     * @param customerId the deciding customer (actor)
     * @return the event
     */
    public static NotificationEvent pointRateDecision(Project project, boolean confirmed, UUID customerId) {
        Map<String, String> params = new LinkedHashMap<>();
        putMoney(params, project.getPointRate(), project);
        NotificationType type = confirmed
                ? NotificationType.ADMIN_POINT_RATE_CONFIRMED
                : NotificationType.ADMIN_POINT_RATE_RE_ESTIMATE_REQUESTED;
        return eventScopedById(List.of(type), project.getId(), null, customerId, params);
    }

    /**
     * C5 {@code INVOICE_CREATED}: a new invoice was issued. Dedup per invoice. A Change Request invoice (US-30)
     * produces an in-app-only event (SD-epic-4 §8: no CR email).
     *
     * @param invoice the created (saved) invoice
     * @param project the invoice's project
     * @return the event
     */
    public static NotificationEvent invoiceCreated(Invoice invoice, Project project) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put(P_INVOICE_NUMBER, invoice.getInvoiceNumber());
        params.put(P_INVOICE_KIND, invoice.getKind() == null ? null : invoice.getKind().name());
        putMoney(params, invoice.getAmount(), project);
        params.put(P_DUE_DATE, businessDate(invoice.getDueAt()));
        return event(List.of(NotificationType.INVOICE_CREATED), project.getId(), invoice.getId(), null,
                String.valueOf(invoice.getId()), params, isChangeRequestInvoice(invoice));
    }

    /**
     * C3 {@code CONTRACT_SIGNED}: Orivo signed the contract and the project moved to BUILD (no separate stage event).
     * Dedup per project.
     *
     * @param project      the project
     * @param contract     the project's contract record
     * @param actorAdminId the signing admin
     * @return the event
     */
    public static NotificationEvent contractSigned(Project project, Contract contract, UUID actorAdminId) {
        return event(List.of(NotificationType.CONTRACT_SIGNED), project.getId(), null, actorAdminId,
                String.valueOf(project.getId()), contractParams(contract));
    }

    /**
     * C4 {@code STAGE_ADVANCED}: an admin advanced the project. Producers publish it only for step
     * {@link ProjectStep#HANDOVER}. Param {@code stage} is the step's derived stage name (US-67: same value as
     * before, stored rows untouched). Dedup per project and stage.
     *
     * @param project      the project
     * @param step         the new step
     * @param actorAdminId the admin who advanced the project
     * @return the event
     */
    public static NotificationEvent stageAdvanced(Project project, ProjectStep step, UUID actorAdminId) {
        ProjectStage stage = step.getStage();
        Map<String, String> params = new LinkedHashMap<>();
        params.put(P_STAGE, stage.name());
        return event(List.of(NotificationType.STAGE_ADVANCED), project.getId(), null, actorAdminId,
                project.getId() + ":" + stage.name(), params);
    }

    /**
     * C4 {@code PROJECT_STATUS_CHANGED}: an admin changed the project status ({@code ProjectLifecycleService},
     * US-123..US-125: COMPLETED, PAUSED, CANCELLED, or ACTIVE = resumed), once per change. Dedup per event.
     *
     * @param project     the project
     * @param status      the new status
     * @param reason      the admin's customer-visible reason; null when the change has none
     * @param actorUserId the user who caused the change
     * @return the event
     */
    public static NotificationEvent projectStatusChanged(Project project, ProjectStatus status, String reason,
                                                         UUID actorUserId) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put(P_STATUS, status.name());
        params.put(P_REASON, reason);
        return eventScopedById(List.of(NotificationType.PROJECT_STATUS_CHANGED), project.getId(), null, actorUserId,
                params);
    }

    /**
     * A1 {@code ADMIN_PROJECT_CREATED}: a customer submitted a project; ACTIVE admins are notified. Project code,
     * name and customer name come from the project columns. Dedup per project.
     *
     * @param project    the saved project
     * @param customerId the submitting customer (actor)
     * @return the event
     */
    public static NotificationEvent projectCreated(Project project, UUID customerId) {
        return event(List.of(NotificationType.ADMIN_PROJECT_CREATED), project.getId(), null, customerId,
                String.valueOf(project.getId()), new LinkedHashMap<>());
    }

    /**
     * A2 {@code ADMIN_PRICE_CONFIRMED} / {@code ADMIN_RE_ESTIMATE_REQUESTED}: the customer answered the price
     * estimate; ACTIVE admins are notified. Dedup per event.
     *
     * @param project    the project
     * @param confirmed  true for a confirmation, false for a re-estimate request
     * @param customerId the deciding customer (actor)
     * @return the event
     */
    public static NotificationEvent priceDecision(Project project, boolean confirmed, UUID customerId) {
        Map<String, String> params = new LinkedHashMap<>();
        putMoney(params, project.getPrice(), project);
        NotificationType type = confirmed
                ? NotificationType.ADMIN_PRICE_CONFIRMED
                : NotificationType.ADMIN_RE_ESTIMATE_REQUESTED;
        return eventScopedById(List.of(type), project.getId(), null, customerId, params);
    }

    /**
     * C7 {@code INVOICE_DUE_SOON} / {@code INVOICE_OVERDUE}: a reminder stage of a PENDING invoice was reached
     * (US-54). Owner only. Dedup per invoice ({@code INVOICE_DUE_SOON:{invoiceId}}) or per invoice and overdue stage
     * ({@code INVOICE_OVERDUE:{invoiceId}:{1|3|7}}). In-app only for a Change Request invoice (US-30).
     *
     * @param invoice      the invoice
     * @param project      the invoice's project
     * @param stage        the reached stage
     * @param daysUntilDue {@code dueDate - today} in days (0..3 for due soon, negative when overdue)
     * @return the event
     */
    public static NotificationEvent invoiceReminder(Invoice invoice, Project project, ReminderStage stage,
                                                    long daysUntilDue) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put(P_INVOICE_NUMBER, invoice.getInvoiceNumber());
        putMoney(params, invoice.getAmount(), project);
        params.put(P_DUE_DATE, businessDate(invoice.getDueAt()));
        if (stage == ReminderStage.DUE_SOON) {
            params.put(P_DAYS_LEFT, String.valueOf(Math.max(0, daysUntilDue)));
        } else {
            params.put(P_DAYS_OVERDUE, String.valueOf(Math.max(1, -daysUntilDue)));
        }
        String scope = stage.dedupSuffix() == null ? String.valueOf(invoice.getId())
                : invoice.getId() + ":" + stage.dedupSuffix();
        return event(List.of(stage.notificationType()), project.getId(), invoice.getId(), null, scope, params,
                isChangeRequestInvoice(invoice));
    }

    /**
     * Converts a stored UTC wall time to its {@code YYYY-MM-DD} business date (Asia/Ho_Chi_Minh).
     */
    static String businessDate(LocalDateTime utcWallTime) {
        if (utcWallTime == null) {
            return null;
        }
        return LocalDate.ofInstant(AppTime.toInstant(utcWallTime), AppTime.BUSINESS_ZONE).toString();
    }

    /**
     * C2 {@code CONTRACT_READY}: the contract was generated for the first time; the owner submits the signer information next.
     * Dedup per project.
     *
     * @param project  the project
     * @param contract the project's contract record
     * @return the event
     */
    public static NotificationEvent contractReady(Project project, Contract contract) {
        return event(List.of(NotificationType.CONTRACT_READY), project.getId(), null, null,
                String.valueOf(project.getId()), contractParams(contract));
    }

    /**
     * A3 {@code ADMIN_CUSTOMER_SIGNED}: the customer signed the contract; ACTIVE admins are notified. Dedup per
     * project.
     *
     * @param project    the project
     * @param contract   the project's contract record
     * @param customerId the signing customer (actor)
     * @return the event
     */
    public static NotificationEvent customerSigned(Project project, Contract contract, UUID customerId) {
        return event(List.of(NotificationType.ADMIN_CUSTOMER_SIGNED), project.getId(), null, customerId,
                String.valueOf(project.getId()), contractParams(contract));
    }

    /**
     * {@code ADMIN_IDENTITY_VERIFICATION_REQUIRED} (US-116): the owner submitted or changed the signer information;
     * ACTIVE admins must verify the identity. Dedup per project and document revision.
     *
     * @param project    the project
     * @param contract   the regenerated contract record
     * @param customerId the submitting customer (actor)
     * @return the event
     */
    public static NotificationEvent identityVerificationRequired(Project project, Contract contract, UUID customerId) {
        return event(List.of(NotificationType.ADMIN_IDENTITY_VERIFICATION_REQUIRED), project.getId(), null, customerId,
                revisionScope(project, contract), contractParams(contract));
    }

    /**
     * {@code IDENTITY_VERIFIED} (US-116): an admin verified the identity, the owner can sign the contract. Never
     * carries the method or note. Dedup per project and document revision.
     *
     * @param project      the project
     * @param contract     the project's contract record
     * @param actorAdminId the verifying admin
     * @return the event
     */
    public static NotificationEvent identityVerified(Project project, Contract contract, UUID actorAdminId) {
        return event(List.of(NotificationType.IDENTITY_VERIFIED), project.getId(), null, actorAdminId,
                revisionScope(project, contract), contractParams(contract));
    }

    /**
     * {@code SIGNING_PROCESS_CHANGED} (US-118) for a contract generated before the release and not signed: the owner must
     * confirm the signer information again. Dedup per project and document revision, so a restart never notifies twice.
     *
     * @param project  the project
     * @param contract the project's contract record
     * @return the event (no actor)
     */
    public static NotificationEvent signingProcessChanged(Project project, Contract contract) {
        return event(List.of(NotificationType.SIGNING_PROCESS_CHANGED), project.getId(), null, null,
                revisionScope(project, contract), contractParams(contract));
    }

    /**
     * {@code SIGNING_PROCESS_CHANGED} (US-118) for an unsigned CR appendix that was generated again: Orivo verifies the
     * identity first. Emailed too, unlike the other CR types. Dedup per CR and appendix revision.
     *
     * @param cr      the CR with its new appendix
     * @param project the CR's project
     * @return the event (no actor)
     */
    public static NotificationEvent crSigningProcessChanged(ChangeRequest cr, Project project) {
        return event(List.of(NotificationType.SIGNING_PROCESS_CHANGED), project.getId(), null, null,
                appendixScope(cr), crParams(cr));
    }

    private static String revisionScope(Project project, Contract contract) {
        return project.getId() + ":" + contract.getRevision();
    }

    /**
     * Epic-4 {@code ADMIN_CR_CREATED} (US-24): the owner created a Change Request; ACTIVE admins (minus the actor)
     * are notified in-app only (the type has no email). Params {@code crCode}, {@code changeRequestId}. Dedup per CR.
     *
     * @param cr         the saved CR (id and seq set)
     * @param project    the CR's project
     * @param customerId the creating customer (actor)
     * @return the event
     */
    public static NotificationEvent crCreated(ChangeRequest cr, Project project, UUID customerId) {
        return event(List.of(NotificationType.ADMIN_CR_CREATED), project.getId(), null, customerId,
                String.valueOf(cr.getId()), crParams(cr));
    }

    /**
     * Epic-4 {@code CR_REJECTED} (US-25): an admin rejected a Change Request; the project owner is notified in-app
     * only. Params {@code crCode}, {@code changeRequestId} (never the reason). Dedup per CR.
     *
     * @param cr           the rejected CR
     * @param project      the CR's project
     * @param actorAdminId the rejecting admin
     * @return the event
     */
    public static NotificationEvent crRejected(ChangeRequest cr, Project project, UUID actorAdminId) {
        return event(List.of(NotificationType.CR_REJECTED), project.getId(), null, actorAdminId,
                String.valueOf(cr.getId()), crParams(cr));
    }

    /**
     * Epic-4 {@code CR_HANDOVER} (US-65): an admin moved the owner's Change Request from BUILD to HANDOVER; the
     * project owner is notified in-app only. Params {@code crCode}, {@code changeRequestId}. Dedup per CR.
     *
     * @param cr           the CR, already at step HANDOVER
     * @param project      the CR's project
     * @param actorAdminId the acting admin
     * @return the event
     */
    public static NotificationEvent crHandover(ChangeRequest cr, Project project, UUID actorAdminId) {
        return event(List.of(NotificationType.CR_HANDOVER), project.getId(), null, actorAdminId,
                String.valueOf(cr.getId()), crParams(cr));
    }

    /**
     * Epic-4 {@code CR_COMPLETED} (US-65): an admin marked the owner's Change Request completed; the project owner
     * is notified in-app only. Params {@code crCode}, {@code changeRequestId}. Dedup per CR.
     *
     * @param cr           the completed CR
     * @param project      the CR's project
     * @param actorAdminId the acting admin
     * @return the event
     */
    public static NotificationEvent crCompleted(ChangeRequest cr, Project project, UUID actorAdminId) {
        return event(List.of(NotificationType.CR_COMPLETED), project.getId(), null, actorAdminId,
                String.valueOf(cr.getId()), crParams(cr));
    }

    /**
     * Epic-4 {@code CR_CANCELLED} (US-65): an admin cancelled the owner's Change Request at BUILD/HANDOVER; the
     * project owner is notified in-app only. Params {@code crCode}, {@code changeRequestId} (never the reason).
     * Dedup per CR.
     *
     * @param cr           the cancelled CR
     * @param project      the CR's project
     * @param actorAdminId the acting admin
     * @return the event
     */
    public static NotificationEvent crCancelled(ChangeRequest cr, Project project, UUID actorAdminId) {
        return event(List.of(NotificationType.CR_CANCELLED), project.getId(), null, actorAdminId,
                String.valueOf(cr.getId()), crParams(cr));
    }

    /**
     * Epic-4 {@code CR_PRICE_ESTIMATED} (US-26, SD-epic-4 §3.1): an admin sent or re-sent the CR price; the project
     * owner is notified in-app only. Params {@code crCode}, {@code changeRequestId}, {@code amount},
     * {@code deposit}, {@code currency} (the CR currency), {@code revision}. Dedup per event (every send is a new
     * fact); the producer skips an unchanged re-send while waiting for confirmation.
     *
     * @param cr           the CR, already carrying the new price and deposit
     * @param project      the CR's project
     * @param revision     true when a price had already been sent before
     * @param actorAdminId the admin who sent the price
     * @return the event
     */
    public static NotificationEvent crPriceEstimated(ChangeRequest cr, Project project, boolean revision,
                                                     UUID actorAdminId) {
        Map<String, String> params = crParams(cr);
        params.put(P_AMOUNT, cr.getPrice() == null ? null : cr.getPrice().toPlainString());
        params.put(P_DEPOSIT, cr.getDeposit() == null ? null : cr.getDeposit().toPlainString());
        params.put(P_CURRENCY, ProjectMoney.orDefault(cr.getCurrency()).name());
        params.put(P_REVISION, String.valueOf(revision));
        return eventScopedById(List.of(NotificationType.CR_PRICE_ESTIMATED), project.getId(), null, actorAdminId,
                params);
    }

    /**
     * Epic-4 {@code CR_APPENDIX_READY} (US-27): the CR appendix was generated; the project owner is notified in-app
     * only. Params {@code crCode}, {@code changeRequestId}. Dedup per CR, so a retried generation never notifies twice.
     *
     * @param cr      the CR whose appendix is ready
     * @param project the CR's project
     * @return the event (no actor: system generation, the owner is always notified)
     */
    public static NotificationEvent crAppendixReady(ChangeRequest cr, Project project) {
        return event(List.of(NotificationType.CR_APPENDIX_READY), project.getId(), null, null,
                String.valueOf(cr.getId()), crParams(cr));
    }

    /**
     * Epic-4 {@code ADMIN_CR_VERIFICATION_REQUIRED} (US-117): an appendix was generated; ACTIVE admins must verify the
     * identity before the owner can sign. In-app only. Params {@code crCode}, {@code changeRequestId}. Dedup per CR
     * and appendix revision.
     *
     * @param cr      the CR whose appendix waits for the verification
     * @param project the CR's project
     * @return the event (no actor: every ACTIVE admin is notified, also the one who retried the generation)
     */
    public static NotificationEvent crVerificationRequired(ChangeRequest cr, Project project) {
        return event(List.of(NotificationType.ADMIN_CR_VERIFICATION_REQUIRED), project.getId(), null, null,
                appendixScope(cr), crParams(cr));
    }

    /**
     * Epic-4 {@code CR_IDENTITY_VERIFIED} (US-117): an admin verified the identity, the owner can sign the appendix.
     * In-app only, never carries the method or note. Params {@code crCode}, {@code changeRequestId}. Dedup per CR and
     * appendix revision.
     *
     * @param cr           the verified CR
     * @param project      the CR's project
     * @param actorAdminId the verifying admin
     * @return the event
     */
    public static NotificationEvent crIdentityVerified(ChangeRequest cr, Project project, UUID actorAdminId) {
        return event(List.of(NotificationType.CR_IDENTITY_VERIFIED), project.getId(), null, actorAdminId,
                appendixScope(cr), crParams(cr));
    }

    private static String appendixScope(ChangeRequest cr) {
        return cr.getId() + ":" + cr.getAppendixRevision();
    }

    /**
     * Epic-4 {@code ADMIN_CR_CUSTOMER_SIGNED} (US-28): the owner signed the CR appendix; ACTIVE admins (minus the
     * actor) are notified in-app only. Params {@code crCode}, {@code changeRequestId}. Dedup per CR.
     *
     * @param cr         the signed CR
     * @param project    the CR's project
     * @param customerId the signing owner (actor)
     * @return the event
     */
    public static NotificationEvent crCustomerSigned(ChangeRequest cr, Project project, UUID customerId) {
        return event(List.of(NotificationType.ADMIN_CR_CUSTOMER_SIGNED), project.getId(), null, customerId,
                String.valueOf(cr.getId()), crParams(cr));
    }

    private static Map<String, String> crParams(ChangeRequest cr) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put(P_CR_CODE, ChangeRequestMapper.code(cr.getSeq()));
        params.put(P_CHANGE_REQUEST_ID, cr.getId() == null ? null : cr.getId().toString());
        return params;
    }

    private static Map<String, String> contractParams(Contract contract) {
        Map<String, String> params = new LinkedHashMap<>();
        if (contract != null && contract.getContractNumber() != null) {
            params.put(P_CONTRACT_NUMBER, contract.getContractNumber());
        }
        return params;
    }

    private static void putMoney(Map<String, String> params, BigDecimal amount, Project project) {
        if (amount != null) {
            params.put(P_AMOUNT, amount.toPlainString());
        }
        params.put(P_CURRENCY, ProjectMoney.currencyOf(project).name());
    }

    private static NotificationEvent eventScopedById(List<NotificationType> types, UUID projectId, UUID invoiceId,
                                                     UUID actorUserId, Map<String, String> params) {
        params.values().removeIf(v -> v == null);
        UUID eventId = UUID.randomUUID();
        return new NotificationEvent(eventId, types, projectId, invoiceId, actorUserId, eventId.toString(),
                params, Instant.now());
    }

    private static NotificationEvent event(List<NotificationType> types, UUID projectId, UUID invoiceId,
                                           UUID actorUserId, String dedupScope, Map<String, String> params) {
        return event(types, projectId, invoiceId, actorUserId, dedupScope, params, false);
    }

    private static NotificationEvent event(List<NotificationType> types, UUID projectId, UUID invoiceId,
                                           UUID actorUserId, String dedupScope, Map<String, String> params,
                                           boolean inAppOnly) {
        params.values().removeIf(v -> v == null);
        return new NotificationEvent(UUID.randomUUID(), types, projectId, invoiceId, actorUserId, dedupScope,
                params, Instant.now(), inAppOnly);
    }

    /**
     * Tells whether an invoice belongs to a Change Request (US-30). Its events are in-app only (SD-epic-4 §8). Only
     * the association is checked, the lazy CR is never initialised.
     *
     * @param invoice the invoice
     * @return true for a CR invoice
     */
    public static boolean isChangeRequestInvoice(Invoice invoice) {
        return invoice != null && invoice.getChangeRequest() != null;
    }
}
