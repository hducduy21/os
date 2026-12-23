package com.orivo.OS.service;

import com.orivo.OS.entity.ChatChannelMember;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.repository.ChatChannelMemberRepository;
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
    @Mock
    private ChatChannelMemberRepository chatChannelMemberRepository;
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
    @CsvSource({"PAID, ACTIVE", "OVERDUE, ACTIVE", "PENDING, COMPLETED", "PENDING, CANCELLED", "PENDING, PAUSED",
            "CANCELLED, ACTIVE", "CANCELLED, CANCELLED"})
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

    // ---- chat emails (US-58-BE-2, SD-epic-5 §14.4) ----

    private static final LocalDateTime QUEUED_AT = LocalDateTime.of(2026, 12, 18, 10, 0);

    @Test
    void cancelReason_chatEmailMemberNeverRead_isSent() {
        UUID channelId = activeRecipient();
        when(chatChannelMemberRepository.findByChannelIdAndUserId(channelId, userId))
                .thenReturn(Optional.of(ChatChannelMember.builder().build()));

        assertThat(guard.cancelReason(chatEmail(channelId, QUEUED_AT))).isEmpty();
    }

    @Test
    void cancelReason_chatEmailReadBeforeQueued_isSent() {
        UUID channelId = activeRecipient();
        when(chatChannelMemberRepository.findByChannelIdAndUserId(channelId, userId)).thenReturn(Optional.of(
                ChatChannelMember.builder().lastReadAt(QUEUED_AT.minusSeconds(1)).build()));

        assertThat(guard.cancelReason(chatEmail(channelId, QUEUED_AT))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 1, 3600})
    void cancelReason_chatEmailReadAtOrAfterQueued_cancelsAsAlreadyRead(long secondsAfter) {
        UUID channelId = activeRecipient();
        when(chatChannelMemberRepository.findByChannelIdAndUserId(channelId, userId)).thenReturn(Optional.of(
                ChatChannelMember.builder().lastReadAt(QUEUED_AT.plusSeconds(secondsAfter)).build()));

        assertThat(guard.cancelReason(chatEmail(channelId, QUEUED_AT))).contains(EmailSendGuard.CHAT_ALREADY_READ);
    }

    @Test
    void cancelReason_chatEmailNoLongerMember_cancels() {
        UUID channelId = activeRecipient();
        when(chatChannelMemberRepository.findByChannelIdAndUserId(channelId, userId)).thenReturn(Optional.empty());

        assertThat(guard.cancelReason(chatEmail(channelId, QUEUED_AT))).contains(EmailSendGuard.NOT_CHANNEL_MEMBER);
    }

    @Test
    void cancelReason_chatEmailChannelDeleted_cancelsWithoutMemberLookup() {
        activeRecipient();

        assertThat(guard.cancelReason(chatEmail(null, QUEUED_AT))).contains(EmailSendGuard.NOT_CHANNEL_MEMBER);
        verifyNoInteractions(chatChannelMemberRepository);
    }

    @Test
    void cancelReason_chatEmailWithoutQueuedTime_readCheckIsSkipped() {
        UUID channelId = activeRecipient();
        when(chatChannelMemberRepository.findByChannelIdAndUserId(channelId, userId)).thenReturn(Optional.of(
                ChatChannelMember.builder().lastReadAt(QUEUED_AT).build()));

        assertThat(guard.cancelReason(chatEmail(channelId, null))).isEmpty();
    }

    @Test
    void cancelReason_chatEmailInactiveRecipient_cancelsBeforeMembershipCheck() {
        when(userRepository.findById(userId))
                .thenReturn(Optional.of(User.builder().status(UserStatus.BANNED).build()));

        assertThat(guard.cancelReason(chatEmail(UUID.randomUUID(), QUEUED_AT)))
                .contains(EmailSendGuard.RECIPIENT_NOT_ACTIVE);
        verifyNoInteractions(chatChannelMemberRepository);
    }

    @Test
    void cancelReason_otherTypesNeverLookAtChatMembership() {
        when(userRepository.findById(userId))
                .thenReturn(Optional.of(User.builder().status(UserStatus.ACTIVE).build()));

        assertThat(guard.cancelReason(email("INVOICE_CREATED", null))).isEmpty();
        verifyNoInteractions(chatChannelMemberRepository);
    }

    private UUID activeRecipient() {
        when(userRepository.findById(userId))
                .thenReturn(Optional.of(User.builder().status(UserStatus.ACTIVE).build()));
        return UUID.randomUUID();
    }

    private ClaimedEmail chatEmail(UUID channelId, LocalDateTime createdAt) {
        return new ClaimedEmail(UUID.randomUUID(), userId, "CHAT_UNREAD_MESSAGES", null, null, "c@example.com", "s",
                "t", "h", 1, channelId, createdAt);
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

    @ParameterizedTest
    @CsvSource({"COMPLETED, true", "PAUSED, false", "CANCELLED, false"})
    void cancelReason_queuedChangeRequestReminder(ProjectStatus projectStatus, boolean sent) {
        UUID invoiceId = activeRecipientWithInvoice(InvoiceStatus.PENDING, projectStatus);
        invoiceRepository.findWithProjectById(invoiceId).orElseThrow()
                .setChangeRequest(new com.orivo.OS.entity.ChangeRequest());

        assertThat(guard.cancelReason(email("INVOICE_OVERDUE", invoiceId)).isEmpty()).isEqualTo(sent);
    }
}
