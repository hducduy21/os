package com.orivo.OS.service.impl;

import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.InvoiceReminder;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ReminderStage;
import com.orivo.OS.repository.InvoiceReminderRepository;
import com.orivo.OS.repository.InvoiceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link InvoiceReminderTxImpl}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class InvoiceReminderTxImplTest {

    private static final Instant NOW = Instant.parse("2026-12-16T02:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);

    @Mock
    private InvoiceRepository invoiceRepository;
    @Mock
    private InvoiceReminderRepository reminderRepository;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private final UUID invoiceId = UUID.randomUUID();
    private InvoiceReminderTxImpl tx;
    private Invoice invoice;

    @BeforeEach
    void setUp() {
        tx = new InvoiceReminderTxImpl(invoiceRepository, reminderRepository, eventPublisher,
                Clock.fixed(NOW, ZoneOffset.UTC));
        Project project = Project.builder().id(UUID.randomUUID()).status(ProjectStatus.ACTIVE)
                .budgetCurrency(BudgetCurrency.VND).build();
        invoice = Invoice.builder().id(invoiceId).invoiceNumber("INV-1").amount(new BigDecimal("100"))
                .status(InvoiceStatus.PENDING).dueAt(LocalDateTime.of(2026, 12, 18, 3, 0)).project(project)
                .build();
    }

    @Test
    void remind_recordsStageBeforePublishingAndLeavesStatus() {
        when(invoiceRepository.findWithProjectById(invoiceId)).thenReturn(Optional.of(invoice));

        assertThat(tx.remind(invoiceId, ReminderStage.DUE_SOON, TODAY)).isTrue();

        ArgumentCaptor<InvoiceReminder> row = ArgumentCaptor.forClass(InvoiceReminder.class);
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        InOrder order = inOrder(reminderRepository, eventPublisher);
        order.verify(reminderRepository).saveAndFlush(row.capture());
        order.verify(eventPublisher).publishEvent(event.capture());
        assertThat(row.getValue().getInvoiceId()).isEqualTo(invoiceId);
        assertThat(row.getValue().getStage()).isEqualTo(ReminderStage.DUE_SOON);
        assertThat(row.getValue().getBusinessDate()).isEqualTo(TODAY);
        assertThat(row.getValue().getCreatedAt()).isEqualTo(LocalDateTime.of(2026, 12, 16, 2, 0));
        NotificationEvent published = (NotificationEvent) event.getValue();
        assertThat(published.types()).containsExactly(NotificationType.INVOICE_DUE_SOON);
        assertThat(published.params()).containsEntry("daysLeft", "2");
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PENDING);
        verify(invoiceRepository, never()).save(any(Invoice.class));
    }

    @ParameterizedTest
    @EnumSource(value = InvoiceStatus.class, names = "PENDING", mode = EnumSource.Mode.EXCLUDE)
    void remind_invoiceNoLongerPending_skips(InvoiceStatus status) {
        invoice.setStatus(status);
        when(invoiceRepository.findWithProjectById(invoiceId)).thenReturn(Optional.of(invoice));

        assertThat(tx.remind(invoiceId, ReminderStage.DUE_SOON, TODAY)).isFalse();

        verifyNoInteractions(reminderRepository, eventPublisher);
    }

    @Test
    void remind_invoiceGone_skips() {
        when(invoiceRepository.findWithProjectById(invoiceId)).thenReturn(Optional.empty());

        assertThat(tx.remind(invoiceId, ReminderStage.DUE_SOON, TODAY)).isFalse();

        verifyNoInteractions(reminderRepository, eventPublisher);
    }

    @Test
    void remind_stageAlreadyProcessed_sendsNothing() {
        when(invoiceRepository.findWithProjectById(invoiceId)).thenReturn(Optional.of(invoice));
        when(reminderRepository.existsByInvoiceIdAndStage(invoiceId, ReminderStage.DUE_SOON)).thenReturn(true);

        assertThat(tx.remind(invoiceId, ReminderStage.DUE_SOON, TODAY)).isFalse();

        verify(reminderRepository, never()).saveAndFlush(any());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void remind_concurrentDuplicate_publishesNothing() {
        when(invoiceRepository.findWithProjectById(invoiceId)).thenReturn(Optional.of(invoice));
        when(reminderRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> tx.remind(invoiceId, ReminderStage.DUE_SOON, TODAY))
                .isInstanceOf(DataIntegrityViolationException.class);

        verifyNoInteractions(eventPublisher);
    }
}
