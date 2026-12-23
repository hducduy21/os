package com.orivo.OS.service;

import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.entity.enums.ProjectCompletionBlocker;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link ProjectStatusPolicy} (US-122..US-125).
 *
 * @author Claude Code
 */
class ProjectStatusPolicyTest {

    private final List<Invoice> paidInFull = List.of(
            invoice(InvoiceKind.DEPOSIT, InvoiceStatus.PAID, "900"),
            invoice(InvoiceKind.FINAL_BALANCE, InvoiceStatus.PAID, "2100"));

    @Test
    void requireActive_active_passes() {
        assertThatCode(() -> ProjectStatusPolicy.requireActive(project(ProjectStatus.ACTIVE, ProjectStep.BUILD)))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStatus.class, names = {"COMPLETED", "CANCELLED"})
    void requireActive_finishedProject_throws(ProjectStatus status) {
        assertError(() -> ProjectStatusPolicy.requireActive(project(status, ProjectStep.BUILD)),
                ErrorCode.PROJECT_NOT_ACTIVE);
    }

    @Test
    void completionBlocker_everythingPaidAtHandover_isEmpty() {
        Project project = project(ProjectStatus.ACTIVE, ProjectStep.HANDOVER);

        assertThat(ProjectStatusPolicy.completionBlocker(project, paidInFull)).isEmpty();
        assertThatCode(() -> ProjectStatusPolicy.requireCompletable(project, paidInFull)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStatus.class, names = {"COMPLETED", "CANCELLED"})
    void completion_notActive_isBlockedBeforeAnyOtherRule(ProjectStatus status) {
        assertBlocked(project(status, ProjectStep.BUILD), List.of(), ProjectCompletionBlocker.NOT_ACTIVE,
                ErrorCode.INVALID_PROJECT_STATUS);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = "HANDOVER", mode = EnumSource.Mode.EXCLUDE)
    void completion_notAtHandover_isBlocked(ProjectStep step) {
        assertBlocked(project(ProjectStatus.ACTIVE, step), paidInFull, ProjectCompletionBlocker.NOT_AT_HANDOVER,
                ErrorCode.INVALID_STEP);
    }

    @Test
    void completion_balanceDueButNotIssued_isBlocked() {
        assertBlocked(project(ProjectStatus.ACTIVE, ProjectStep.HANDOVER),
                List.of(invoice(InvoiceKind.DEPOSIT, InvoiceStatus.PAID, "900")),
                ProjectCompletionBlocker.BALANCE_NOT_ISSUED, ErrorCode.FINAL_BALANCE_NOT_ISSUED);
    }

    @ParameterizedTest
    @CsvSource({"DEPOSIT, FINAL_BALANCE", "FINAL_BALANCE, DEPOSIT"})
    void completion_anyUnpaidProjectInvoice_isBlocked(InvoiceKind paid, InvoiceKind unpaid) {
        assertBlocked(project(ProjectStatus.ACTIVE, ProjectStep.HANDOVER),
                List.of(invoice(paid, InvoiceStatus.PAID, "900"), invoice(unpaid, InvoiceStatus.PENDING, "900")),
                ProjectCompletionBlocker.INVOICES_NOT_PAID, ErrorCode.PROJECT_INVOICES_NOT_PAID);
    }

    @Test
    void completion_unpaidChangeRequestInvoice_doesNotBlock() {
        Invoice cr = invoice(InvoiceKind.DEPOSIT, InvoiceStatus.PENDING, "500");
        cr.setChangeRequest(new ChangeRequest());

        assertThat(ProjectStatusPolicy.completionBlocker(project(ProjectStatus.ACTIVE, ProjectStep.HANDOVER),
                List.of(paidInFull.get(0), paidInFull.get(1), cr))).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"AWAITING_CONFIRMATION, PAID", "PAID, AWAITING_CONFIRMATION", "PENDING, AWAITING_CONFIRMATION",
            "AWAITING_CONFIRMATION, OVERDUE"})
    void completion_reportedTransfer_isBlockedBeforeUnpaidInvoices(InvoiceStatus deposit, InvoiceStatus balance) {
        List<Invoice> invoices = List.of(
                invoice(InvoiceKind.DEPOSIT, deposit, "900"),
                invoice(InvoiceKind.FINAL_BALANCE, balance, "2100"));

        assertBlocked(project(ProjectStatus.ACTIVE, ProjectStep.HANDOVER), invoices,
                ProjectCompletionBlocker.TRANSFER_NOT_CONFIRMED, ErrorCode.TRANSFER_NOT_CONFIRMED);
    }

    @Test
    void completion_balanceNotIssuedComesBeforeReportedTransfer() {
        List<Invoice> invoices = List.of(invoice(InvoiceKind.DEPOSIT, InvoiceStatus.AWAITING_CONFIRMATION, "900"));

        assertBlocked(project(ProjectStatus.ACTIVE, ProjectStep.HANDOVER), invoices,
                ProjectCompletionBlocker.BALANCE_NOT_ISSUED, ErrorCode.FINAL_BALANCE_NOT_ISSUED);
    }

    @Test
    void completion_reportedChangeRequestTransfer_doesNotBlock() {
        Invoice cr = invoice(InvoiceKind.DEPOSIT, InvoiceStatus.AWAITING_CONFIRMATION, "500");
        cr.setChangeRequest(new ChangeRequest());
        List<Invoice> invoices = new ArrayList<>(paidInFull);
        invoices.add(cr);

        assertThat(ProjectStatusPolicy.completionBlocker(project(ProjectStatus.ACTIVE, ProjectStep.HANDOVER),
                invoices)).isEmpty();
    }

    @Test
    void completion_noPriceOrNothingLeftToBill_needsNoBalanceInvoice() {
        Project noPrice = project(ProjectStatus.ACTIVE, ProjectStep.HANDOVER);
        noPrice.setPrice(null);
        assertThat(ProjectStatusPolicy.completionBlocker(noPrice, List.of())).isEmpty();

        assertThat(ProjectStatusPolicy.completionBlocker(project(ProjectStatus.ACTIVE, ProjectStep.HANDOVER),
                List.of(invoice(InvoiceKind.DEPOSIT, InvoiceStatus.PAID, "3000")))).isEmpty();
    }

    private static void assertBlocked(Project project, List<Invoice> invoices, ProjectCompletionBlocker blocker,
                                      ErrorCode error) {
        assertThat(ProjectStatusPolicy.completionBlocker(project, invoices)).contains(blocker);
        assertError(() -> ProjectStatusPolicy.requireCompletable(project, invoices), error);
    }

    private static void assertError(Runnable call, ErrorCode expected) {
        assertThatThrownBy(call::run)
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(expected);
    }

    private static Project project(ProjectStatus status, ProjectStep step) {
        return Project.builder().status(status).step(step).price(new BigDecimal("3000")).build();
    }

    private static Invoice invoice(InvoiceKind kind, InvoiceStatus status, String amount) {
        return Invoice.builder().kind(kind).status(status).amount(new BigDecimal(amount)).build();
    }

    @ParameterizedTest(name = "{0} -> {1} allowed={2}")
    @CsvSource({
            "ACTIVE, PAUSED, true", "PAUSED, ACTIVE, true",
            "PAUSED, PAUSED, false", "ACTIVE, ACTIVE, false",
            "COMPLETED, PAUSED, false", "COMPLETED, ACTIVE, false",
            "CANCELLED, PAUSED, false", "CANCELLED, ACTIVE, false",
            "ACTIVE, COMPLETED, false", "PAUSED, COMPLETED, false",
            "ACTIVE, CANCELLED, true", "PAUSED, CANCELLED, true",
            "COMPLETED, CANCELLED, false", "CANCELLED, CANCELLED, false"
    })
    void requireTransition_matrix(ProjectStatus from, ProjectStatus to, boolean allowed) {
        Project project = project(from, ProjectStep.BUILD);

        if (allowed) {
            assertThatCode(() -> ProjectStatusPolicy.requireTransition(project, to)).doesNotThrowAnyException();
        } else {
            assertError(() -> ProjectStatusPolicy.requireTransition(project, to), ErrorCode.INVALID_PROJECT_STATUS);
        }
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NONE", value = {
            "ACTIVE, NONE, NONE, NONE",
            "COMPLETED, NONE, NONE, PROJECT_NOT_ACTIVE",
            "PAUSED, PROJECT_PAUSED, NONE, PROJECT_PAUSED",
            "CANCELLED, PROJECT_CANCELLED, PROJECT_CANCELLED, PROJECT_NOT_ACTIVE"
    })
    void guards_perStatus(ProjectStatus status, ErrorCode editable, ErrorCode notCancelled, ErrorCode active) {
        Project project = project(status, ProjectStep.BUILD);

        assertGuard(() -> ProjectStatusPolicy.requireEditable(project), editable);
        assertGuard(() -> ProjectStatusPolicy.requireNotCancelled(project), notCancelled);
        assertGuard(() -> ProjectStatusPolicy.requireActive(project), active);
    }

    @Test
    void requireCompletable_pausedProject_reportsPausedWhileTheViewStaysNotActive() {
        Project project = project(ProjectStatus.PAUSED, ProjectStep.HANDOVER);

        assertError(() -> ProjectStatusPolicy.requireCompletable(project, paidInFull), ErrorCode.PROJECT_PAUSED);
        assertThat(ProjectStatusPolicy.completionBlocker(project, paidInFull))
                .contains(ProjectCompletionBlocker.NOT_ACTIVE);
    }

    private static void assertGuard(Runnable call, ErrorCode expected) {
        if (expected == null) {
            assertThatCode(call::run).doesNotThrowAnyException();
        } else {
            assertError(call, expected);
        }
    }

    @Test
    void invoiceStatus_pendingOverdueAndAwaitingConfirmationAreUnpaid() {
        assertThat(java.util.Arrays.stream(InvoiceStatus.values()).filter(InvoiceStatus::isUnpaid))
                .containsExactly(InvoiceStatus.PENDING, InvoiceStatus.OVERDUE,
                        InvoiceStatus.AWAITING_CONFIRMATION);
    }

    // ---- continuous projects (US-141)

    private static Project continuous(ProjectStep step) {
        return Project.builder().status(ProjectStatus.ACTIVE).step(step)
                .contractType(ProjectContractType.CONTINUOUS).pointRate(new BigDecimal("2")).build();
    }

    @Test
    void completion_continuousAtBuildWithoutAnyInvoice_isReady() {
        assertThat(ProjectStatusPolicy.completionBlocker(continuous(ProjectStep.BUILD), List.of())).isEmpty();
    }

    @Test
    void completion_continuousIgnoresVoidedInvoices() {
        assertThat(ProjectStatusPolicy.completionBlocker(continuous(ProjectStep.BUILD), List.of(
                invoice(InvoiceKind.PERIOD, InvoiceStatus.PAID, "10"),
                invoice(InvoiceKind.PERIOD, InvoiceStatus.CANCELLED, "20")))).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, names = "BUILD", mode = EnumSource.Mode.EXCLUDE)
    void completion_continuousNotAtBuild_isBlocked(ProjectStep step) {
        assertBlocked(continuous(step), List.of(), ProjectCompletionBlocker.NOT_AT_BUILD, ErrorCode.INVALID_STEP);
    }

    @ParameterizedTest
    @EnumSource(value = InvoiceStatus.class, names = {"PENDING", "OVERDUE"})
    void completion_continuousUnpaidPeriodInvoice_isBlocked(InvoiceStatus status) {
        assertBlocked(continuous(ProjectStep.BUILD), List.of(invoice(InvoiceKind.PERIOD, status, "10")),
                ProjectCompletionBlocker.INVOICES_NOT_PAID, ErrorCode.PROJECT_INVOICES_NOT_PAID);
    }

    @Test
    void completion_continuousReportedTransfer_winsOverUnpaid() {
        assertBlocked(continuous(ProjectStep.BUILD), List.of(
                        invoice(InvoiceKind.PERIOD, InvoiceStatus.PENDING, "10"),
                        invoice(InvoiceKind.PERIOD, InvoiceStatus.AWAITING_CONFIRMATION, "10")),
                ProjectCompletionBlocker.TRANSFER_NOT_CONFIRMED, ErrorCode.TRANSFER_NOT_CONFIRMED);
    }
}
