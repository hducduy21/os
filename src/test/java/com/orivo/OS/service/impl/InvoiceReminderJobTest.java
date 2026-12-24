package com.orivo.OS.service.impl;

import static org.mockito.Mockito.verifyNoMoreInteractions;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.entity.enums.ReminderStage;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.service.InvoiceReminderTx;
import com.orivo.OS.service.ReminderCandidate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link InvoiceReminderJob}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class InvoiceReminderJobTest {

    /** 2026-12-16 00:30 in Vietnam, still 2026-12-15 in UTC. */
    private static final Instant NOW = Instant.parse("2026-12-15T17:30:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);

    @Mock
    private InvoiceRepository invoiceRepository;
    @Mock
    private InvoiceReminderTx reminderTx;

    private InvoiceReminderJob job;

    @BeforeEach
    void setUp() {
        job = new InvoiceReminderJob(invoiceRepository, reminderTx, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void run_usesTheVietnamBusinessDateAndUtcBound() {
        candidates();

        job.run();

        // start of 2026-12-20 in Vietnam
        verify(invoiceRepository).findReminderCandidates(InvoiceStatus.PENDING,
                LocalDateTime.of(2026, 12, 19, 17, 0));
        verifyNoInteractions(reminderTx);
    }

    @Test
    void runFor_stageFollowsTheVietnamDueDate() {
        // 17:00 UTC on the 15th is the 16th in Vietnam: due today, not overdue
        ReminderCandidate dueToday = candidate(LocalDateTime.of(2026, 12, 15, 17, 0));
        ReminderCandidate overdue = candidate(LocalDateTime.of(2026, 12, 15, 16, 59));
        candidates(dueToday, overdue);
        when(reminderTx.remind(dueToday.invoiceId(), ReminderStage.DUE_SOON, TODAY)).thenReturn(true);
        when(reminderTx.remind(overdue.invoiceId(), ReminderStage.OVERDUE_1, TODAY)).thenReturn(true);

        assertThat(job.runFor(TODAY)).isEqualTo(2);
    }

    @Test
    void runFor_skippedAndNotYetDueAreNotCounted() {
        ReminderCandidate processed = candidate(LocalDateTime.of(2026, 12, 16, 5, 0));
        ReminderCandidate notYet = candidate(LocalDateTime.of(2026, 12, 30, 5, 0));
        candidates(processed, notYet);
        when(reminderTx.remind(processed.invoiceId(), ReminderStage.DUE_SOON, TODAY)).thenReturn(false);

        assertThat(job.runFor(TODAY)).isZero();
    }

    @Test
    void runFor_oneFailingInvoiceDoesNotStopTheOthers() {
        ReminderCandidate duplicate = candidate(LocalDateTime.of(2026, 12, 16, 5, 0));
        ReminderCandidate broken = candidate(LocalDateTime.of(2026, 12, 16, 5, 0));
        ReminderCandidate fine = candidate(LocalDateTime.of(2026, 12, 16, 5, 0));
        candidates(duplicate, broken, fine);
        when(reminderTx.remind(duplicate.invoiceId(), ReminderStage.DUE_SOON, TODAY))
                .thenThrow(new DataIntegrityViolationException("duplicate"));
        when(reminderTx.remind(broken.invoiceId(), ReminderStage.DUE_SOON, TODAY))
                .thenThrow(new IllegalStateException("boom"));
        when(reminderTx.remind(fine.invoiceId(), ReminderStage.DUE_SOON, TODAY)).thenReturn(true);

        assertThat(job.runFor(TODAY)).isEqualTo(1);
    }

    @Test
    void run_neverThrows() {
        when(invoiceRepository.findReminderCandidates(any(), any()))
                .thenThrow(new IllegalStateException("db down"));

        assertThatCode(job::run).doesNotThrowAnyException();
    }

    private void candidates(ReminderCandidate... candidates) {
        when(invoiceRepository.findReminderCandidates(any(), any())).thenReturn(List.of(candidates));
    }

    private static ReminderCandidate candidate(LocalDateTime dueAt) {
        return new ReminderCandidate(UUID.randomUUID(), dueAt);
    }

    @Test
    void runFor_longOverdueInvoiceAfterAResume_getsOnlyTheLatestStage() {
        ReminderCandidate old = candidate(LocalDateTime.of(2026, 11, 1, 5, 0));
        candidates(old);
        when(reminderTx.remind(old.invoiceId(), ReminderStage.OVERDUE_7, TODAY)).thenReturn(true);

        assertThat(job.runFor(TODAY)).isEqualTo(1);

        verify(reminderTx).remind(old.invoiceId(), ReminderStage.OVERDUE_7, TODAY);
        verifyNoMoreInteractions(reminderTx);
    }
}
