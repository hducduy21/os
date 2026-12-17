package com.orivo.OS.service;

import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link EmailSendGuard}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class EmailSendGuardTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private InvoiceRepository invoiceRepository;
    @InjectMocks
    private EmailSendGuard guard;

    private final UUID userId = UUID.randomUUID();

    @ParameterizedTest
    @EnumSource(UserStatus.class)
    void cancelReason_onlyActiveRecipientsAreSent(UserStatus status) {
        when(userRepository.findById(userId)).thenReturn(Optional.of(User.builder().status(status).build()));

        Optional<String> reason = guard.cancelReason(email());

        assertThat(reason).isEqualTo(status == UserStatus.ACTIVE
                ? Optional.empty() : Optional.of(EmailSendGuard.RECIPIENT_NOT_ACTIVE));
    }

    @Test
    void cancelReason_recipientGone_cancels() {
        when(userRepository.findById(userId)).thenReturn(Optional.empty());

        assertThat(guard.cancelReason(email())).contains(EmailSendGuard.RECIPIENT_NOT_ACTIVE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"INVOICE_DUE_SOON", "INVOICE_OVERDUE"})
    void cancelReason_reminderForPendingInvoiceOnActiveProject_isSent(String type) {
        UUID invoiceId = activeRecipientWithInvoice(InvoiceStatus.PENDING, ProjectStatus.ACTIVE);

        assertThat(guard.cancelReason(email(type, invoiceId))).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"PAID, ACTIVE", "OVERDUE, ACTIVE", "PENDING, COMPLETED", "PENDING, CANCELLED"})
    void cancelReason_reminderNoLongerDue_cancels(InvoiceStatus invoiceStatus, ProjectStatus projectStatus) {
        UUID invoiceId = activeRecipientWithInvoice(invoiceStatus, projectStatus);

        assertThat(guard.cancelReason(email("INVOICE_OVERDUE", invoiceId)))
                .contains(EmailSendGuard.REMINDER_NO_LONGER_DUE);
    }

    @Test
    void cancelReason_reminderWithoutOrWithMissingInvoice_cancels() {
        when(userRepository.findById(userId))
                .thenReturn(Optional.of(User.builder().status(UserStatus.ACTIVE).build()));
        UUID gone = UUID.randomUUID();
        when(invoiceRepository.findWithProjectById(gone)).thenReturn(Optional.empty());

        assertThat(guard.cancelReason(email("INVOICE_DUE_SOON", null)))
                .contains(EmailSendGuard.REMINDER_NO_LONGER_DUE);
        assertThat(guard.cancelReason(email("INVOICE_DUE_SOON", gone)))
                .contains(EmailSendGuard.REMINDER_NO_LONGER_DUE);
    }

    @Test
    void cancelReason_otherTypesNeverLookAtTheInvoice() {
        when(userRepository.findById(userId))
                .thenReturn(Optional.of(User.builder().status(UserStatus.ACTIVE).build()));

        assertThat(guard.cancelReason(email("INVOICE_CREATED", UUID.randomUUID()))).isEmpty();
        assertThat(guard.cancelReason(email(null, null))).isEmpty();
        verifyNoInteractions(invoiceRepository);
    }

    private UUID activeRecipientWithInvoice(InvoiceStatus invoiceStatus, ProjectStatus projectStatus) {
        UUID invoiceId = UUID.randomUUID();
        when(userRepository.findById(userId))
                .thenReturn(Optional.of(User.builder().status(UserStatus.ACTIVE).build()));
        Invoice invoice = Invoice.builder().id(invoiceId).status(invoiceStatus).dueAt(LocalDateTime.now())
                .project(Project.builder().status(projectStatus).build()).build();
        when(invoiceRepository.findWithProjectById(invoiceId)).thenReturn(Optional.of(invoice));
        return invoiceId;
    }

    private ClaimedEmail email(String type, UUID invoiceId) {
        return new ClaimedEmail(UUID.randomUUID(), userId, type, invoiceId, null, "c@example.com", "s", "t", "h", 1);
    }

    private ClaimedEmail email() {
        return new ClaimedEmail(UUID.randomUUID(), userId, "PAYMENT_RECEIVED", null, null, "c@example.com", "s",
                "t", "h", 1);
    }
}
