package com.orivo.OS.service;

import com.orivo.OS.entity.ProjectLead;
import java.time.LocalDateTime;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.ParameterizedTest;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.ReminderStage;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests of {@link NotificationEvents} and {@link NotificationEvent}.
 *
 * @author Claude Code
 */
class NotificationEventsTest {

    private final Project project = Project.builder().id(UUID.randomUUID()).name("Shop")
            .budgetCurrency(BudgetCurrency.USD).build();

    @Test
    void paymentReceived_capturesValuesAndDedupsPerInvoice() {
        UUID invoiceId = UUID.randomUUID();
        UUID admin = UUID.randomUUID();
        Invoice invoice = Invoice.builder().id(invoiceId).invoiceNumber("INV-1")
                .amount(new BigDecimal("1200.50")).build();

        NotificationEvent event = NotificationEvents.paymentReceived(invoice, project, admin);

        assertThat(event.types())
                .containsExactly(NotificationType.PAYMENT_RECEIVED, NotificationType.ADMIN_PAYMENT_RECEIVED);
        assertThat(event.projectId()).isEqualTo(project.getId());
        assertThat(event.invoiceId()).isEqualTo(invoiceId);
        assertThat(event.actorUserId()).isEqualTo(admin);
        assertThat(event.params())
                .isEqualTo(Map.of("invoiceNumber", "INV-1", "amount", "1200.50", "currency", "USD"));
        assertThat(event.dedupKey(NotificationType.PAYMENT_RECEIVED)).isEqualTo("PAYMENT_RECEIVED:" + invoiceId);
        assertThat(event.eventId()).isNotNull();
        assertThat(event.occurredAt()).isNotNull();
    }

    @Test
    void paymentReceived_missingValuesAreOmittedFromParams() {
        Invoice invoice = Invoice.builder().id(UUID.randomUUID()).build();

        NotificationEvent event = NotificationEvents.paymentReceived(invoice, project, null);

        assertThat(event.params()).isEqualTo(Map.of("currency", "USD"));
        assertThat(event.actorUserId()).isNull();
    }

    @Test
    void contractEvents_dedupPerProjectAndTolerateMissingNumber() {
        UUID customer = UUID.randomUUID();
        Contract numbered = Contract.builder().contractNumber("FP-1").build();

        NotificationEvent ready = NotificationEvents.contractReady(project, numbered);
        NotificationEvent signed = NotificationEvents.customerSigned(project, null, customer);

        assertThat(ready.params()).isEqualTo(Map.of("contractNumber", "FP-1"));
        assertThat(ready.actorUserId()).isNull();
        assertThat(ready.dedupKey(NotificationType.CONTRACT_READY))
                .isEqualTo("CONTRACT_READY:" + project.getId());
        assertThat(signed.types()).containsExactly(NotificationType.ADMIN_CUSTOMER_SIGNED);
        assertThat(signed.actorUserId()).isEqualTo(customer);
        assertThat(signed.params()).isEmpty();
    }

    @Test
    void identityEvents_dedupPerDocumentRevisionAndNeverCarryTheNoteOrMethod() {
        UUID actor = UUID.randomUUID();
        project.setIdentityVerificationNote("SECRET-NOTE");
        project.setIdentityVerificationMethod(com.orivo.OS.entity.enums.IdentityVerificationMethod.IN_PERSON);
        Contract contract = Contract.builder().contractNumber("FP-1").build();
        contract.setRevision(2);

        NotificationEvent required = NotificationEvents.identityVerificationRequired(project, contract, actor);
        NotificationEvent verified = NotificationEvents.identityVerified(project, contract, actor);

        assertThat(required.types()).containsExactly(NotificationType.ADMIN_IDENTITY_VERIFICATION_REQUIRED);
        assertThat(verified.types()).containsExactly(NotificationType.IDENTITY_VERIFIED);
        assertThat(verified.dedupKey(NotificationType.IDENTITY_VERIFIED))
                .isEqualTo("IDENTITY_VERIFIED:" + project.getId() + ":2");
        assertThat(verified.params()).isEqualTo(Map.of("contractNumber", "FP-1"));
        assertThat(required.params()).isEqualTo(verified.params());
        assertThat(verified.toString()).doesNotContain("SECRET-NOTE", "IN_PERSON");
        contract.setRevision(3);
        assertThat(NotificationEvents.identityVerificationRequired(project, contract, actor)
                .dedupKey(NotificationType.ADMIN_IDENTITY_VERIFICATION_REQUIRED))
                .isNotEqualTo(required.dedupKey(NotificationType.ADMIN_IDENTITY_VERIFICATION_REQUIRED));
    }

    @Test
    void event_copiesCollectionsAndNormalisesNulls() {
        Map<String, String> params = new HashMap<>(Map.of("stage", "BUILD"));

        NotificationEvent event = new NotificationEvent(UUID.randomUUID(), null, null, null, null, "x", params, null);
        params.put("stage", "HANDOVER");

        assertThat(event.types()).isEqualTo(List.of());
        assertThat(event.params()).isEqualTo(Map.of("stage", "BUILD"));
        assertThatThrownBy(() -> event.params().put("a", "b")).isInstanceOf(UnsupportedOperationException.class);
        assertThat(new NotificationEvent(UUID.randomUUID(), null, null, null, null, "x", null, null).params())
                .isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"2026-12-31T16:59:59, 2026-12-31", "2026-12-31T17:00:00, 2027-01-01"})
    void invoiceCreated_dueDateIsTheVietnamBusinessDate(LocalDateTime utc, String expected) {
        Invoice invoice = Invoice.builder().id(UUID.randomUUID()).dueAt(utc).build();

        assertThat(NotificationEvents.invoiceCreated(invoice, project).params()).containsEntry("dueDate", expected);
    }

    @Test
    void invoiceCreated_missingValuesAreOmitted() {
        NotificationEvent event = NotificationEvents.invoiceCreated(
                Invoice.builder().id(UUID.randomUUID()).build(), project);

        assertThat(event.params()).isEqualTo(Map.of("currency", "USD"));
    }

    @Test
    void perEventTypes_dedupByEventIdSoRepeatedFactsAreNotCollapsed() {
        NotificationEvent first = NotificationEvents.projectStatusChanged(project, ProjectStatus.CANCELLED, null, null);
        NotificationEvent second = NotificationEvents.projectStatusChanged(project, ProjectStatus.CANCELLED, null, null);

        assertThat(first.dedupKey(NotificationType.PROJECT_STATUS_CHANGED))
                .isNotEqualTo(second.dedupKey(NotificationType.PROJECT_STATUS_CHANGED));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "DUE_SOON,  3,   INVOICE_DUE_SOON, daysLeft,    3,  NULL",
            "DUE_SOON,  0,   INVOICE_DUE_SOON, daysLeft,    0,  NULL",
            "OVERDUE_1, -2,  INVOICE_OVERDUE,  daysOverdue, 2,  1",
            "OVERDUE_3, -3,  INVOICE_OVERDUE,  daysOverdue, 3,  3",
            "OVERDUE_7, -40, INVOICE_OVERDUE,  daysOverdue, 40, 7"
    })
    void invoiceReminder_carriesActualDaysAndStageDedup(ReminderStage stage, long daysUntilDue,
            NotificationType type, String daysKey, String days, String dedupSuffix) {
        UUID invoiceId = UUID.randomUUID();
        // 18:00 UTC is already the next day in Vietnam
        Invoice invoice = Invoice.builder().id(invoiceId).invoiceNumber("INV-1").amount(new BigDecimal("10.00"))
                .dueAt(LocalDateTime.of(2026, 12, 30, 18, 0)).build();

        NotificationEvent event = NotificationEvents.invoiceReminder(invoice, project, stage, daysUntilDue);

        assertThat(event.types()).containsExactly(type);
        assertThat(event.params()).isEqualTo(Map.of("invoiceNumber", "INV-1", "amount", "10.00", "currency", "USD",
                "dueDate", "2026-12-31", daysKey, days));
        assertThat(event.invoiceId()).isEqualTo(invoiceId);
        assertThat(event.actorUserId()).isNull();
        assertThat(event.dedupKey(type))
                .isEqualTo(type + ":" + invoiceId + (dedupSuffix == null ? "" : ":" + dedupSuffix));
    }

    @Test
    void crCreated_targetsAdminsOncePerChangeRequestWithCodeAndId() {
        UUID customer = UUID.randomUUID();
        ChangeRequest cr = ChangeRequest.builder().id(UUID.randomUUID()).seq(2).build();

        NotificationEvent event = NotificationEvents.crCreated(cr, project, customer);

        assertThat(event.types()).containsExactly(NotificationType.ADMIN_CR_CREATED);
        assertThat(event.projectId()).isEqualTo(project.getId());
        assertThat(event.invoiceId()).isNull();
        assertThat(event.actorUserId()).isEqualTo(customer);
        assertThat(event.dedupKey(NotificationType.ADMIN_CR_CREATED)).isEqualTo("ADMIN_CR_CREATED:" + cr.getId());
        assertThat(event.params()).isEqualTo(Map.of("crCode", "CR-02", "changeRequestId", cr.getId().toString()));
        assertThat(event.inAppOnly()).isFalse();
    }

    @Test
    void crRejected_targetsTheOwnerOncePerChangeRequestWithoutTheReason() {
        UUID admin = UUID.randomUUID();
        ChangeRequest cr = ChangeRequest.builder().id(UUID.randomUUID()).seq(3).rejectionReason("secret").build();

        NotificationEvent event = NotificationEvents.crRejected(cr, project, admin);

        assertThat(event.types()).containsExactly(NotificationType.CR_REJECTED);
        assertThat(event.projectId()).isEqualTo(project.getId());
        assertThat(event.actorUserId()).isEqualTo(admin);
        assertThat(event.dedupKey(NotificationType.CR_REJECTED)).isEqualTo("CR_REJECTED:" + cr.getId());
        assertThat(event.params()).isEqualTo(Map.of("crCode", "CR-03", "changeRequestId", cr.getId().toString()));
    }

    @Test
    void crPriceEstimated_carriesCrCurrencyAndTermsAndDedupsPerEvent() {
        ChangeRequest cr = ChangeRequest.builder().id(UUID.randomUUID()).seq(1).currency(BudgetCurrency.VND)
                .price(new BigDecimal("2000.00")).deposit(new BigDecimal("500.00")).build();

        NotificationEvent first = NotificationEvents.crPriceEstimated(cr, project, false, UUID.randomUUID());
        NotificationEvent second = NotificationEvents.crPriceEstimated(cr, project, true, UUID.randomUUID());

        assertThat(first.types()).containsExactly(NotificationType.CR_PRICE_ESTIMATED);
        // the CR currency wins over the project currency (USD)
        assertThat(first.params()).isEqualTo(Map.of("crCode", "CR-01", "changeRequestId", cr.getId().toString(),
                "amount", "2000.00", "deposit", "500.00", "currency", "VND", "revision", "false"));
        assertThat(second.params()).containsEntry("revision", "true");
        assertThat(first.dedupKey(NotificationType.CR_PRICE_ESTIMATED))
                .isNotEqualTo(second.dedupKey(NotificationType.CR_PRICE_ESTIMATED));
    }

    @Test
    void crAppendixReady_hasNoActorAndDedupsPerChangeRequest() {
        ChangeRequest cr = ChangeRequest.builder().id(UUID.randomUUID()).seq(2).build();

        NotificationEvent event = NotificationEvents.crAppendixReady(cr, project);

        assertThat(event.types()).containsExactly(NotificationType.CR_APPENDIX_READY);
        assertThat(event.projectId()).isEqualTo(project.getId());
        assertThat(event.actorUserId()).isNull();
        assertThat(event.dedupKey(NotificationType.CR_APPENDIX_READY)).isEqualTo("CR_APPENDIX_READY:" + cr.getId());
        assertThat(event.params()).isEqualTo(Map.of("crCode", "CR-02", "changeRequestId", cr.getId().toString()));
    }

    @Test
    void crIdentityEvents_dedupPerAppendixRevisionAndNeverCarryTheNoteOrMethod() {
        UUID admin = UUID.randomUUID();
        ChangeRequest cr = ChangeRequest.builder().id(UUID.randomUUID()).seq(3).appendixRevision(1)
                .identityVerificationNote("SECRET-NOTE")
                .identityVerificationMethod(com.orivo.OS.entity.enums.IdentityVerificationMethod.IN_PERSON).build();
        Map<String, String> params = Map.of("crCode", "CR-03", "changeRequestId", cr.getId().toString());

        NotificationEvent required = NotificationEvents.crVerificationRequired(cr, project);
        NotificationEvent verified = NotificationEvents.crIdentityVerified(cr, project, admin);

        assertThat(required.types()).containsExactly(NotificationType.ADMIN_CR_VERIFICATION_REQUIRED);
        assertThat(required.actorUserId()).isNull();
        assertThat(required.params()).isEqualTo(params);
        assertThat(required.dedupKey(NotificationType.ADMIN_CR_VERIFICATION_REQUIRED))
                .isEqualTo("ADMIN_CR_VERIFICATION_REQUIRED:" + cr.getId() + ":1");
        assertThat(verified.types()).containsExactly(NotificationType.CR_IDENTITY_VERIFIED);
        assertThat(verified.actorUserId()).isEqualTo(admin);
        assertThat(verified.params()).isEqualTo(params);
        assertThat(verified.dedupKey(NotificationType.CR_IDENTITY_VERIFIED))
                .isEqualTo("CR_IDENTITY_VERIFIED:" + cr.getId() + ":1");
    }

    @Test
    void crCustomerSigned_targetsAdminsOncePerChangeRequest() {
        UUID customer = UUID.randomUUID();
        ChangeRequest cr = ChangeRequest.builder().id(UUID.randomUUID()).seq(4).build();

        NotificationEvent event = NotificationEvents.crCustomerSigned(cr, project, customer);

        assertThat(event.types()).containsExactly(NotificationType.ADMIN_CR_CUSTOMER_SIGNED);
        assertThat(event.actorUserId()).isEqualTo(customer);
        assertThat(event.dedupKey(NotificationType.ADMIN_CR_CUSTOMER_SIGNED))
                .isEqualTo("ADMIN_CR_CUSTOMER_SIGNED:" + cr.getId());
        assertThat(event.params()).containsEntry("crCode", "CR-04");
    }

    @Test
    void invoiceEvents_areInAppOnlyOnlyForChangeRequestInvoices() {
        Invoice own = Invoice.builder().id(UUID.randomUUID()).dueAt(LocalDateTime.of(2026, 12, 30, 0, 0)).build();
        Invoice cr = Invoice.builder().id(UUID.randomUUID()).dueAt(own.getDueAt())
                .changeRequest(ChangeRequest.builder().id(UUID.randomUUID()).seq(1).build()).build();

        for (Invoice invoice : List.of(own, cr)) {
            boolean inAppOnly = invoice == cr;
            assertThat(NotificationEvents.isChangeRequestInvoice(invoice)).isEqualTo(inAppOnly);
            assertThat(NotificationEvents.invoiceCreated(invoice, project).inAppOnly()).isEqualTo(inAppOnly);
            assertThat(NotificationEvents.paymentReceived(invoice, project, null).inAppOnly()).isEqualTo(inAppOnly);
            assertThat(NotificationEvents.invoiceReminder(invoice, project, ReminderStage.DUE_SOON, 3).inAppOnly())
                    .isEqualTo(inAppOnly);
            assertThat(NotificationEvents.invoiceReminder(invoice, project, ReminderStage.OVERDUE_1, -1)
                    .inAppOnly()).isEqualTo(inAppOnly);
        }
        assertThat(NotificationEvents.isChangeRequestInvoice(null)).isFalse();
    }

    @Test
    void crLifecycleEvents_carryCodeAndIdOnlyAndDedupPerCr() {
        UUID crId = UUID.randomUUID();
        UUID admin = UUID.randomUUID();
        ChangeRequest cr = ChangeRequest.builder().id(crId).seq(2).cancelReason("secret reason").build();
        Map<NotificationType, NotificationEvent> events = Map.of(
                NotificationType.CR_HANDOVER, NotificationEvents.crHandover(cr, project, admin),
                NotificationType.CR_COMPLETED, NotificationEvents.crCompleted(cr, project, admin),
                NotificationType.CR_CANCELLED, NotificationEvents.crCancelled(cr, project, admin));

        events.forEach((type, event) -> {
            assertThat(event.types()).containsExactly(type);
            assertThat(event.projectId()).isEqualTo(project.getId());
            assertThat(event.invoiceId()).isNull();
            assertThat(event.actorUserId()).isEqualTo(admin);
            assertThat(event.params()).isEqualTo(Map.of("crCode", "CR-02", "changeRequestId", crId.toString()));
            assertThat(event.dedupKey(type)).isEqualTo(type.name() + ":" + crId);
        });
    }

    @Test
    void invoiceCreated_isInAppOnlyOnlyForCrInvoices() {
        Invoice crBalance = Invoice.builder().id(UUID.randomUUID()).invoiceNumber("INV-2")
                .changeRequest(ChangeRequest.builder().id(UUID.randomUUID()).seq(1).build()).build();
        Invoice own = Invoice.builder().id(UUID.randomUUID()).invoiceNumber("INV-3").build();

        assertThat(NotificationEvents.invoiceCreated(crBalance, project).inAppOnly()).isTrue();
        assertThat(NotificationEvents.invoiceCreated(own, project).inAppOnly()).isFalse();
    }

    @Test
    void leadEvents_carryIdsOnly() {
        ProjectLead lead = com.orivo.OS.support.LeadTestData.draft();
        NotificationEvent created = NotificationEvents.leadCreated(lead);

        assertThat(created.types()).containsExactly(NotificationType.ADMIN_LEAD_CREATED);
        assertThat(created.projectId()).isNull();
        assertThat(created.params()).containsOnly(Map.entry("leadId", lead.getId().toString()),
                Map.entry("projectType", "WEBSITE"));

        Project project = Project.builder().id(UUID.randomUUID()).build();
        UUID customer = UUID.randomUUID();
        NotificationEvent claimed = NotificationEvents.leadClaimed(lead, project, customer);
        assertThat(claimed.types()).containsExactly(NotificationType.ADMIN_LEAD_CLAIMED);
        assertThat(claimed.projectId()).isEqualTo(project.getId());
        assertThat(claimed.params()).containsOnly(Map.entry("leadId", lead.getId().toString()));
    }

    @ParameterizedTest
    @CsvSource({"PAUSED", "ACTIVE", "CANCELLED"})
    void projectStatusChanged_pauseAndResume_carryStatusAndReason(ProjectStatus status) {
        UUID admin = UUID.randomUUID();

        NotificationEvent event = NotificationEvents.projectStatusChanged(project, status, "Waiting <b>", admin);

        assertThat(event.types()).containsExactly(NotificationType.PROJECT_STATUS_CHANGED);
        assertThat(event.projectId()).isEqualTo(project.getId());
        assertThat(event.actorUserId()).isEqualTo(admin);
        assertThat(event.params()).isEqualTo(Map.of("status", status.name(), "reason", "Waiting <b>"));
    }

    @Test
    void projectStatusChanged_withoutReason_omitsTheParam() {
        assertThat(NotificationEvents.projectStatusChanged(project, ProjectStatus.COMPLETED, null, null).params())
                .isEqualTo(Map.of("status", "COMPLETED"));
    }

    @Test
    void paymentAfterCancel_targetsAdminsByEmailTooAndDedupsPerInvoice() {
        ChangeRequest cr = ChangeRequest.builder().id(UUID.randomUUID()).seq(1).build();
        Invoice invoice = Invoice.builder().id(UUID.randomUUID()).invoiceNumber("INV-2026-0009")
                .amount(new java.math.BigDecimal("500")).changeRequest(cr).build();

        var event = NotificationEvents.paymentAfterCancel(invoice, project);

        assertThat(event.types()).containsExactly(NotificationType.ADMIN_PAYMENT_AFTER_CANCEL);
        assertThat(event.projectId()).isEqualTo(project.getId());
        assertThat(event.invoiceId()).isEqualTo(invoice.getId());
        assertThat(event.actorUserId()).isNull();
        assertThat(event.inAppOnly()).isFalse();
        assertThat(event.params()).containsEntry("invoiceNumber", "INV-2026-0009").containsKeys("amount", "currency");
        assertThat(event.dedupKey(NotificationType.ADMIN_PAYMENT_AFTER_CANCEL))
                .isEqualTo("ADMIN_PAYMENT_AFTER_CANCEL:" + invoice.getId());
    }

    @Test
    void transferEvents_emailAlsoForCrInvoicesAndDedupPerClaim() {
        UUID invoiceId = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        LocalDateTime claimedAt = LocalDateTime.of(2026, 12, 23, 3, 0);
        project.setCustomer(User.builder().fullName("An").build());
        Invoice invoice = Invoice.builder().id(invoiceId).invoiceNumber("INV-1").amount(new BigDecimal("100000"))
                .paymentAmount(new BigDecimal("3.85")).paymentCurrency(BudgetCurrency.USD)
                .transferReportedAt(claimedAt)
                .changeRequest(ChangeRequest.builder().id(UUID.randomUUID()).seq(1).build()).build();

        NotificationEvent reported = NotificationEvents.transferReported(invoice, project, actor);
        NotificationEvent returned = NotificationEvents.transferNotReceived(invoice, project, "why", actor);

        assertThat(reported.types()).containsExactly(NotificationType.ADMIN_TRANSFER_REPORTED);
        assertThat(reported.params()).isEqualTo(Map.of("customerName", "An", "projectName", "Shop",
                "invoiceNumber", "INV-1", "amount", "100000", "currency", "USD",
                "paymentAmount", "3.85", "paymentCurrency", "USD"));
        assertThat(returned.types()).containsExactly(NotificationType.TRANSFER_NOT_RECEIVED);
        assertThat(returned.params()).isEqualTo(Map.of("invoiceNumber", "INV-1", "amount", "100000",
                "currency", "USD", "reason", "why"));
        for (NotificationEvent event : List.of(reported, returned)) {
            NotificationType type = event.types().get(0);
            assertThat(event.inAppOnly()).isFalse();
            assertThat(event.invoiceId()).isEqualTo(invoiceId);
            assertThat(event.actorUserId()).isEqualTo(actor);
            assertThat(event.dedupKey(type)).isEqualTo(type + ":" + invoiceId + ":" + claimedAt);
        }
    }

    @ParameterizedTest
    @CsvSource({"true, ADMIN_POINT_RATE_CONFIRMED", "false, ADMIN_POINT_RATE_RE_ESTIMATE_REQUESTED"})
    void pointRateDecision_picksTheTypeAndCarriesTheRate(boolean confirmed, NotificationType type) {
        UUID customerId = UUID.randomUUID();
        Project rated = Project.builder().id(UUID.randomUUID()).pointRate(new BigDecimal("52000.00")).build();

        NotificationEvent event = NotificationEvents.pointRateDecision(rated, confirmed, customerId);

        assertThat(event.types()).containsExactly(type);
        assertThat(event.params()).containsOnlyKeys("amount", "currency").containsEntry("currency", "VND");
        assertThat(new BigDecimal(event.params().get("amount"))).isEqualByComparingTo("52000");
        assertThat(event.actorUserId()).isEqualTo(customerId);
    }
}
