package com.orivo.OS.service;

import org.junit.jupiter.params.provider.EnumSource;
import com.orivo.OS.dto.response.ChangeRequestDetail;
import com.orivo.OS.dto.response.ChangeRequestSummary;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.ChangeRequestAttachment;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.IdentityVerificationMethod;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.ProjectStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link ChangeRequestMapper}.
 *
 * @author Claude Code
 */
class ChangeRequestMapperTest {

    private static final LocalDateTime AT = LocalDateTime.of(2026, 12, 17, 8, 30);

    private final ChangeRequestMapper mapper = new ChangeRequestMapper();

    @ParameterizedTest
    @CsvSource({"1,CR-01", "9,CR-09", "99,CR-99", "100,CR-100"})
    void code_formatsSequence(int seq, String expected) {
        assertThat(ChangeRequestMapper.code(seq)).isEqualTo(expected);
    }

    @Test
    void nullInputs_mapToNull() {
        assertThat(ChangeRequestMapper.code(null)).isNull();
        assertThat(mapper.toSummary(null)).isNull();
        assertThat(mapper.toDetail(null, List.of(), null)).isNull();
        assertThat(mapper.toAttachment(null)).isNull();
    }

    @Test
    void toSummary_mapsListFields() {
        Project project = Project.builder().id(UUID.randomUUID()).build();
        ChangeRequest cr = ChangeRequest.builder().id(UUID.randomUUID()).project(project).seq(3).title("T")
                .currency(BudgetCurrency.USD).price(new BigDecimal("10.00")).createdAt(AT).build();

        ChangeRequestSummary summary = mapper.toSummary(cr);

        assertThat(summary.getId()).isEqualTo(cr.getId());
        assertThat(summary.getProjectId()).isEqualTo(project.getId());
        assertThat(summary.getCode()).isEqualTo("CR-03");
        assertThat(summary.getTitle()).isEqualTo("T");
        assertThat(summary.getStep()).isEqualTo(cr.getStep());
        assertThat(summary.getStatus()).isEqualTo(cr.getStatus());
        assertThat(summary.getCurrency()).isEqualTo(BudgetCurrency.USD);
        assertThat(summary.getPrice()).isEqualByComparingTo("10");
        assertThat(summary.getDeposit()).isEqualByComparingTo("0");
        assertThat(summary.getCreatedAt()).isEqualTo(AppTime.toInstant(AT));
    }

    @Test
    void toDetail_mapsProjectAttachmentsReasonsAndInvoice() {
        Project project = Project.builder().id(UUID.randomUUID()).code("ORV-1").name("Shop")
                .status(ProjectStatus.CANCELLED).build();
        ChangeRequest cr = ChangeRequest.builder().id(UUID.randomUUID()).project(project).seq(1)
                .description("D").rejectionReason("no").rejectedAt(AT).cancelReason("stop").cancelledAt(AT)
                .appendixFileKey("key").build();
        ChangeRequestAttachment attachment = ChangeRequestAttachment.builder().id(UUID.randomUUID())
                .name("a.pdf").contentType("application/pdf").kind("pdf").fileSize(5L).storageKey("secret").build();
        Invoice invoice = Invoice.builder().id(UUID.randomUUID()).invoiceNumber("INV-1")
                .amount(new BigDecimal("7")).dueAt(AT).build();

        ChangeRequestDetail detail = mapper.toDetail(cr, List.of(attachment), invoice);

        assertThat(detail.getProjectCode()).isEqualTo("ORV-1");
        assertThat(detail.getProjectName()).isEqualTo("Shop");
        assertThat(detail.getDescription()).isEqualTo("D");
        assertThat(detail.getRejectionReason()).isEqualTo("no");
        assertThat(detail.getRejectedAt()).isEqualTo(AppTime.toInstant(AT));
        assertThat(detail.getCancelReason()).isEqualTo("stop");
        assertThat(detail.isProjectCancelled()).isTrue();
        assertThat(detail.isAppendixAvailable()).isTrue();
        assertThat(detail.getAttachments()).singleElement().satisfies(a -> {
            assertThat(a.getId()).isEqualTo(attachment.getId());
            assertThat(a.getName()).isEqualTo("a.pdf");
            assertThat(a.getContentType()).isEqualTo("application/pdf");
            assertThat(a.getKind()).isEqualTo("pdf");
            assertThat(a.getFileSize()).isEqualTo(5L);
        });
        assertThat(detail.getDepositInvoice().getInvoiceNumber()).isEqualTo("INV-1");
        assertThat(detail.getDepositInvoice().getDueAt()).isEqualTo(AppTime.toInstant(AT));
    }

    @Test
    void toDetail_emptyCr_isNullSafe() {
        ChangeRequestDetail detail = mapper.toDetail(ChangeRequest.builder().appendixFileKey(" ").build(),
                null, null);

        assertThat(detail.getProjectId()).isNull();
        assertThat(detail.getCode()).isNull();
        assertThat(detail.getAttachments()).isEmpty();
        assertThat(detail.getDepositInvoice()).isNull();
        assertThat(detail.isProjectCancelled()).isFalse();
        assertThat(detail.isAppendixAvailable()).isFalse();
        assertThat(detail.getCreatedAt()).isNull();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void toDetail_identityVerificationRecordIsForAdminsOnly(boolean admin) {
        User verifier = User.builder().fullName("Admin A").build();
        ChangeRequest cr = ChangeRequest.builder().id(UUID.randomUUID()).seq(1).appendixRevision(2)
                .identityVerifiedAt(AT).identityVerifiedBy(verifier)
                .identityVerificationMethod(IdentityVerificationMethod.PHONE_CALL).identityVerificationNote("note")
                .build();

        ChangeRequestDetail detail = mapper.toDetail(cr, List.of(), null, null, admin);

        assertThat(detail.getAppendixRevision()).isEqualTo(2);
        assertThat(detail.getIdentityVerifiedAt()).isEqualTo(AppTime.toInstant(AT));
        if (admin) {
            assertThat(detail.getIdentityVerification().method()).isEqualTo(IdentityVerificationMethod.PHONE_CALL);
            assertThat(detail.getIdentityVerification().note()).isEqualTo("note");
            assertThat(detail.getIdentityVerification().verifiedByName()).isEqualTo("Admin A");
            assertThat(detail.getIdentityVerification().verifiedAt()).isEqualTo(AppTime.toInstant(AT));
        } else {
            assertThat(detail.getIdentityVerification()).isNull();
        }
    }

    @ParameterizedTest
    @EnumSource(ProjectStatus.class)
    void toDetail_exposesTheProjectStatus(ProjectStatus status) {
        ChangeRequest cr = ChangeRequest.builder().id(UUID.randomUUID()).seq(1)
                .project(Project.builder().id(UUID.randomUUID()).status(status).build()).build();

        assertThat(mapper.toDetail(cr, List.of(), null, null, false).getProjectStatus()).isEqualTo(status);
    }
}
