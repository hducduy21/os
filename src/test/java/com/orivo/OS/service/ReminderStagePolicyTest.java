package com.orivo.OS.service;

import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ReminderStage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link ReminderStagePolicy}.
 *
 * @author Claude Code
 */
class ReminderStagePolicyTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);

    @ParameterizedTest
    @CsvSource(nullValues = "NONE", value = {
            "40, NONE", "4, NONE", "3, DUE_SOON", "1, DUE_SOON", "0, DUE_SOON",
            "-1, OVERDUE_1", "-2, OVERDUE_1", "-3, OVERDUE_3", "-6, OVERDUE_3",
            "-7, OVERDUE_7", "-40, OVERDUE_7"
    })
    void latestStage_boundaries(long daysUntilDue, ReminderStage expected) {
        assertThat(ReminderStagePolicy.latestStage(TODAY.plusDays(daysUntilDue), TODAY).orElse(null))
                .isEqualTo(expected);
    }

    @Test
    void latestStage_nullDates_givesNone() {
        assertThat(ReminderStagePolicy.latestStage(null, TODAY)).isEmpty();
        assertThat(ReminderStagePolicy.latestStage(TODAY, null)).isEmpty();
    }

    @Test
    void isRemindable_needsPendingDueDateAndActiveProject() {
        Project active = Project.builder().status(ProjectStatus.ACTIVE).build();
        Invoice invoice = Invoice.builder().status(InvoiceStatus.PENDING).dueAt(LocalDateTime.now())
                .project(active).build();

        assertThat(ReminderStagePolicy.isRemindable(invoice)).isTrue();
        assertThat(ReminderStagePolicy.isRemindable(null)).isFalse();
        invoice.setStatus(InvoiceStatus.PAID);
        assertThat(ReminderStagePolicy.isRemindable(invoice)).isFalse();
        invoice.setStatus(InvoiceStatus.AWAITING_CONFIRMATION);
        assertThat(ReminderStagePolicy.isRemindable(invoice)).isFalse();
        invoice.setStatus(InvoiceStatus.PENDING);
        invoice.setDueAt(null);
        assertThat(ReminderStagePolicy.isRemindable(invoice)).isFalse();
        invoice.setDueAt(LocalDateTime.now());
        invoice.setProject(Project.builder().status(ProjectStatus.COMPLETED).build());
        assertThat(ReminderStagePolicy.isRemindable(invoice)).isFalse();
        invoice.setProject(null);
        assertThat(ReminderStagePolicy.isRemindable(invoice)).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"ACTIVE, false, true", "ACTIVE, true, true", "COMPLETED, false, false", "COMPLETED, true, true",
            "PAUSED, false, false", "PAUSED, true, false", "CANCELLED, false, false", "CANCELLED, true, false"})
    void isRemindable_byProjectStatusAndInvoiceOrigin(ProjectStatus status, boolean changeRequest,
                                                      boolean expected) {
        Invoice invoice = Invoice.builder().status(InvoiceStatus.PENDING).dueAt(LocalDateTime.now())
                .project(Project.builder().status(status).build())
                .changeRequest(changeRequest ? new ChangeRequest() : null).build();

        assertThat(ReminderStagePolicy.isRemindable(invoice)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"ACTIVE, true", "PAUSED, false", "COMPLETED, false", "CANCELLED, true"})
    void isRemindable_periodInvoiceByProjectStatus(ProjectStatus status, boolean expected) {
        Invoice invoice = Invoice.builder().kind(InvoiceKind.PERIOD).status(InvoiceStatus.PENDING)
                .dueAt(LocalDateTime.now()).project(Project.builder().status(status).build()).build();

        assertThat(ReminderStagePolicy.isRemindable(invoice)).isEqualTo(expected);
    }
}
