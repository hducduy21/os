package com.orivo.OS.service;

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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link ProjectStatusPolicy} (US-122, US-123).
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
    @EnumSource(value = ProjectStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void requireActive_otherStatus_throws(ProjectStatus status) {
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
    @EnumSource(value = ProjectStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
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
}
