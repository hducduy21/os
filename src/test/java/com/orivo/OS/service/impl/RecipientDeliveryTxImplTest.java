package com.orivo.OS.service.impl;

import com.orivo.OS.entity.enums.NotificationCategory;
import com.orivo.OS.config.MailDeliveryGate;
import com.orivo.OS.config.PortalProperties;
import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.entity.EmailOutbox;
import com.orivo.OS.entity.enums.EmailOutboxStatus;
import com.orivo.OS.repository.EmailOutboxRepository;
import com.orivo.OS.service.EmailTemplateRenderer;
import com.orivo.OS.service.PortalLinks;
import com.orivo.OS.entity.Notification;
import com.orivo.OS.entity.NotificationPreference;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.NotificationKind;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.repository.NotificationPreferenceRepository;
import com.orivo.OS.repository.NotificationRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.DeliveryOutcome;
import com.orivo.OS.service.NotificationContentRenderer;
import com.orivo.OS.service.NotificationDelivery;
import com.orivo.OS.service.NotificationMessages;
import com.orivo.OS.service.NotificationPreferencePolicy;
import com.orivo.OS.service.NotificationRecipient;
import com.orivo.OS.service.NotificationSubject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link RecipientDeliveryTxImpl} with the real preference policy and renderer.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class RecipientDeliveryTxImplTest {

    @Mock
    private NotificationRepository notificationRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private NotificationPreferenceRepository preferenceRepository;
    @Mock
    private EmailOutboxRepository emailOutboxRepository;
    @Mock
    private MailDeliveryGate mailGate;

    private final UUID userId = UUID.randomUUID();
    private final UUID projectId = UUID.randomUUID();
    private final UUID invoiceId = UUID.randomUUID();
    private RecipientDeliveryTxImpl tx;

    @BeforeEach
    void setUp() {
        NotificationMessages messages = new NotificationMessages();
        NotificationContentRenderer contentRenderer = new NotificationContentRenderer(messages);
        tx = new RecipientDeliveryTxImpl(notificationRepository, userRepository,
                new NotificationPreferencePolicy(preferenceRepository), contentRenderer, emailOutboxRepository,
                new EmailTemplateRenderer(messages, contentRenderer, new PortalLinks(new PortalProperties())),
                mailGate);
    }

    @Test
    void deliver_noPreferenceRow_writesVietnameseRowWithAllFields() {
        User user = User.builder().email("c@example.com").build();
        when(preferenceRepository.findByUserId(userId)).thenReturn(Optional.empty());
        when(userRepository.getReferenceById(userId)).thenReturn(user);
        when(notificationRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));

        assertThat(tx.deliver(delivery(NotificationType.PAYMENT_RECEIVED))).isEqualTo(DeliveryOutcome.CREATED);

        Notification saved = saved();
        assertThat(saved.getUser()).isSameAs(user);
        assertThat(saved.getTitle()).isEqualTo("Đã nhận thanh toán");
        assertThat(saved.getBody()).contains("2.000,00 USD", "INV-1", "Shop");
        assertThat(saved.getKind()).isEqualTo(NotificationKind.PAYMENT);
        assertThat(saved.type()).isEqualTo(NotificationType.PAYMENT_RECEIVED);
        assertThat(saved.getProjectId()).isEqualTo(projectId);
        assertThat(saved.getProjectName()).isEqualTo("Shop");
        assertThat(saved.getProjectCode()).isEqualTo("ORV-2026-0001");
        assertThat(saved.getCustomerName()).isEqualTo("An");
        assertThat(saved.getInvoiceId()).isEqualTo(invoiceId);
        assertThat(saved.getParams()).containsEntry("invoiceNumber", "INV-1");
        assertThat(saved.getDedupKey()).isEqualTo("PAYMENT_RECEIVED:key");
        assertThat(saved.isRead()).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = NotificationType.class, names = {"CR_HANDOVER", "CR_COMPLETED", "CR_CANCELLED"})
    void deliver_crLifecycleTypes_writeInAppRowAndNeverAnOutboxRow(NotificationType type) {
        when(preferenceRepository.findByUserId(userId)).thenReturn(Optional.empty());
        when(notificationRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));

        assertThat(tx.deliver(delivery(type))).isEqualTo(DeliveryOutcome.CREATED);

        verifyNoInteractions(emailOutboxRepository);
    }

    @ParameterizedTest
    @EnumSource(value = NotificationType.class, names = {"CR_HANDOVER", "CR_COMPLETED", "CR_CANCELLED"})
    void deliver_crLifecycleTypes_stageChangesOff_writesNothing(NotificationType type) {
        when(preferenceRepository.findByUserId(userId)).thenReturn(Optional.of(
                NotificationPreference.builder().stageChanges(false).build()));

        tx.deliver(delivery(type));

        verifyNoInteractions(notificationRepository, emailOutboxRepository);
    }

    @Test
    void deliver_englishPreference_rendersEnglish() {
        when(preferenceRepository.findByUserId(userId)).thenReturn(Optional.of(
                NotificationPreference.builder().emailLanguage(EmailLanguage.EN).build()));
        when(notificationRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));

        tx.deliver(delivery(NotificationType.PAYMENT_RECEIVED));

        assertThat(saved().getTitle()).isEqualTo("Payment received");
    }

    @ParameterizedTest
    @EnumSource(value = NotificationType.class, names = {"PAYMENT_RECEIVED", "CONTRACT_READY"})
    void deliver_categoryInAppOff_writesNothingEvenWithEmailOn(NotificationType type) {
        boolean payment = type == NotificationType.PAYMENT_RECEIVED;
        when(preferenceRepository.findByUserId(userId)).thenReturn(Optional.of(NotificationPreference.builder()
                .stageChanges(payment).paymentReceipts(!payment).build()));

        assertThat(tx.deliver(delivery(type))).isEqualTo(DeliveryOutcome.SKIPPED_BY_PREFERENCE);

        verifyNoInteractions(notificationRepository, userRepository);
    }

    @ParameterizedTest
    @EnumSource(NotificationType.class)
    void deliver_ownCategoryOff_writesNothingForAnyType(NotificationType type) {
        boolean payment = type.category() == NotificationCategory.PAYMENT_RECEIPTS;
        when(preferenceRepository.findByUserId(userId)).thenReturn(Optional.of(NotificationPreference.builder()
                .stageChanges(payment).paymentReceipts(!payment).build()));

        assertThat(tx.deliver(delivery(type))).isEqualTo(DeliveryOutcome.SKIPPED_BY_PREFERENCE);

        verifyNoInteractions(notificationRepository);
    }

    @ParameterizedTest
    @EnumSource(value = NotificationType.class, names = {"PAYMENT_RECEIVED", "CONTRACT_READY"})
    void deliver_otherCategoryOff_stillDelivers(NotificationType type) {
        boolean payment = type == NotificationType.PAYMENT_RECEIVED;
        when(preferenceRepository.findByUserId(userId)).thenReturn(Optional.of(NotificationPreference.builder()
                .stageChanges(!payment).paymentReceipts(payment).build()));
        when(notificationRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));

        assertThat(tx.deliver(delivery(type))).isEqualTo(DeliveryOutcome.CREATED);
    }

    @Test
    void deliver_existingDedupKey_isDuplicateWithoutSecondRow() {
        when(preferenceRepository.findByUserId(userId)).thenReturn(Optional.empty());
        when(notificationRepository.existsByUserIdAndDedupKey(userId, "PAYMENT_RECEIVED:key")).thenReturn(true);

        assertThat(tx.deliver(delivery(NotificationType.PAYMENT_RECEIVED))).isEqualTo(DeliveryOutcome.DUPLICATE);

        verify(notificationRepository, never()).saveAndFlush(any());
    }

    @Test
    void deliver_concurrentDuplicate_propagatesTheViolationToRollBack() {
        when(preferenceRepository.findByUserId(userId)).thenReturn(Optional.empty());
        when(notificationRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> tx.deliver(delivery(NotificationType.PAYMENT_RECEIVED)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deliver_runsInItsOwnTransaction() throws Exception {
        Transactional transactional = RecipientDeliveryTxImpl.class
                .getMethod("deliver", NotificationDelivery.class).getAnnotation(Transactional.class);

        assertThat(transactional.propagation()).isEqualTo(Propagation.REQUIRES_NEW);
    }

    @Test
    void deliver_emailAndInAppOn_writesBothWithSameDedupKey() {
        mailOn(activeUser());
        when(notificationRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        when(emailOutboxRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));

        assertThat(tx.deliver(delivery(NotificationType.PAYMENT_RECEIVED))).isEqualTo(DeliveryOutcome.CREATED);

        EmailOutbox row = queued();
        assertThat(row.getRecipientUserId()).isEqualTo(userId);
        assertThat(row.getToEmail()).isEqualTo("c@example.com");
        assertThat(row.getLanguage()).isEqualTo("vi");
        assertThat(row.getNotificationType()).isEqualTo("PAYMENT_RECEIVED");
        assertThat(row.getDedupKey()).isEqualTo(saved().getDedupKey());
        assertThat(row.getInvoiceId()).isEqualTo(invoiceId);
        assertThat(row.getProjectId()).isEqualTo(projectId);
        assertThat(row.getStatus()).isEqualTo(EmailOutboxStatus.PENDING);
        assertThat(row.getAttempts()).isZero();
        assertThat(row.getNextAttemptAt()).isNotNull();
        assertThat(row.getSubject()).isEqualTo("Đã nhận thanh toán cho hóa đơn INV-1");
        assertThat(row.getBodyText()).contains("Xin chào Nguyễn An,");
        assertThat(row.getBodyHtml()).startsWith("<!DOCTYPE html>");
    }

    @Test
    void deliver_englishPreference_queuesEnglishEmail() {
        mailOn(activeUser());
        when(preferenceRepository.findByUserId(userId)).thenReturn(Optional.of(
                NotificationPreference.builder().emailLanguage(EmailLanguage.EN).build()));
        when(notificationRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        when(emailOutboxRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));

        tx.deliver(delivery(NotificationType.PAYMENT_RECEIVED));

        assertThat(queued().getLanguage()).isEqualTo("en");
        assertThat(queued().getSubject()).isEqualTo("Payment received for invoice INV-1");
    }

    @Test
    void deliver_inAppOffEmailOn_queuesEmailOnly() {
        mailOn(activeUser());
        when(preferenceRepository.findByUserId(userId)).thenReturn(Optional.of(
                NotificationPreference.builder().paymentReceipts(false).build()));
        when(emailOutboxRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));

        assertThat(tx.deliver(delivery(NotificationType.PAYMENT_RECEIVED))).isEqualTo(DeliveryOutcome.CREATED);

        verify(emailOutboxRepository).saveAndFlush(any());
        verifyNoInteractions(notificationRepository);
    }

    @Test
    void deliver_emailOffInAppOn_writesInAppOnly() {
        when(preferenceRepository.findByUserId(userId)).thenReturn(Optional.of(
                NotificationPreference.builder().paymentReceiptsEmail(false).build()));
        when(notificationRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));

        assertThat(tx.deliver(delivery(NotificationType.PAYMENT_RECEIVED))).isEqualTo(DeliveryOutcome.CREATED);

        verifyNoInteractions(emailOutboxRepository);
    }

    @Test
    void deliver_mailDisabled_queuesNothing() {
        when(notificationRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));

        assertThat(tx.deliver(delivery(NotificationType.PAYMENT_RECEIVED))).isEqualTo(DeliveryOutcome.CREATED);

        verifyNoInteractions(emailOutboxRepository);
    }

    @ParameterizedTest
    @EnumSource(value = UserStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void deliver_recipientNotActive_queuesNothing(UserStatus status) {
        User user = activeUser();
        user.setStatus(status);
        mailOn(user);
        when(preferenceRepository.findByUserId(userId)).thenReturn(Optional.of(
                NotificationPreference.builder().paymentReceipts(false).build()));

        assertThat(tx.deliver(delivery(NotificationType.PAYMENT_RECEIVED)))
                .isEqualTo(DeliveryOutcome.SKIPPED_BY_PREFERENCE);

        verifyNoInteractions(emailOutboxRepository);
    }

    @Test
    void deliver_recipientGoneOrWithoutAddress_queuesNothing() {
        when(mailGate.isEnabled()).thenReturn(true);
        when(preferenceRepository.findByUserId(userId)).thenReturn(Optional.of(
                NotificationPreference.builder().paymentReceipts(false).build()));
        User blank = activeUser();
        blank.setEmail("  ");
        when(userRepository.findById(userId)).thenReturn(Optional.empty(), Optional.of(blank));

        tx.deliver(delivery(NotificationType.PAYMENT_RECEIVED));
        tx.deliver(delivery(NotificationType.PAYMENT_RECEIVED));

        verifyNoInteractions(emailOutboxRepository);
    }

    @Test
    void deliver_emailAlreadyQueued_isDuplicate() {
        mailOn(activeUser());
        when(notificationRepository.existsByUserIdAndDedupKey(userId, "PAYMENT_RECEIVED:key")).thenReturn(true);
        when(emailOutboxRepository.existsByRecipientUserIdAndDedupKey(userId, "PAYMENT_RECEIVED:key"))
                .thenReturn(true);

        assertThat(tx.deliver(delivery(NotificationType.PAYMENT_RECEIVED))).isEqualTo(DeliveryOutcome.DUPLICATE);

        verify(emailOutboxRepository, never()).saveAndFlush(any());
    }

    @Test
    void deliver_inAppDuplicateButEmailMissing_stillQueuesEmail() {
        mailOn(activeUser());
        when(notificationRepository.existsByUserIdAndDedupKey(userId, "PAYMENT_RECEIVED:key")).thenReturn(true);
        when(emailOutboxRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));

        assertThat(tx.deliver(delivery(NotificationType.PAYMENT_RECEIVED))).isEqualTo(DeliveryOutcome.CREATED);

        verify(emailOutboxRepository).saveAndFlush(any());
        verify(notificationRepository, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @EnumSource(value = NotificationType.class, names = {"ADMIN_CR_CREATED", "CR_REJECTED", "CR_PRICE_ESTIMATED"})
    void deliver_changeRequestType_writesInAppButNeverEmails(NotificationType type) {
        when(mailGate.isEnabled()).thenReturn(true);
        when(notificationRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));

        assertThat(tx.deliver(delivery(type))).isEqualTo(DeliveryOutcome.CREATED);

        assertThat(saved().type()).isEqualTo(type);
        verifyNoInteractions(emailOutboxRepository);
    }

    @Test
    void deliver_changeRequestTypeWithInAppOff_isSkippedEvenWithEmailOn() {
        when(mailGate.isEnabled()).thenReturn(true);
        when(preferenceRepository.findByUserId(userId)).thenReturn(Optional.of(
                NotificationPreference.builder().stageChanges(false).build()));

        assertThat(tx.deliver(delivery(NotificationType.ADMIN_CR_CREATED)))
                .isEqualTo(DeliveryOutcome.SKIPPED_BY_PREFERENCE);

        verifyNoInteractions(notificationRepository, emailOutboxRepository);
    }

    @Test
    void deliver_inAppOnlyEvent_neverEmailsAnEmailCapableType() {
        when(mailGate.isEnabled()).thenReturn(true);
        when(notificationRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        NotificationDelivery base = delivery(NotificationType.PAYMENT_RECEIVED);
        NotificationEvent e = base.event();
        NotificationDelivery inAppOnly = new NotificationDelivery(new NotificationEvent(e.eventId(), e.types(),
                e.projectId(), e.invoiceId(), e.actorUserId(), e.dedupScope(), e.params(), e.occurredAt(), true),
                base.type(), base.recipient(), base.subject());

        assertThat(tx.deliver(inAppOnly)).isEqualTo(DeliveryOutcome.CREATED);

        verifyNoInteractions(emailOutboxRepository);
    }

    private User activeUser() {
        return User.builder().email(" c@example.com ").fullName("Nguyễn An").status(UserStatus.ACTIVE).build();
    }

    private void mailOn(User user) {
        when(mailGate.isEnabled()).thenReturn(true);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    }

    private EmailOutbox queued() {
        ArgumentCaptor<EmailOutbox> captor = ArgumentCaptor.forClass(EmailOutbox.class);
        verify(emailOutboxRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    private Notification saved() {
        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    private NotificationDelivery delivery(NotificationType type) {
        NotificationRecipient owner = new NotificationRecipient(userId, "An", UserStatus.ACTIVE);
        NotificationEvent event = new NotificationEvent(UUID.randomUUID(), List.of(type), projectId, invoiceId, null,
                "key", Map.of("invoiceNumber", "INV-1", "amount", "2000.00", "currency", "USD"), null);
        return new NotificationDelivery(event, type, owner,
                new NotificationSubject(projectId, "ORV-2026-0001", "Shop", BudgetCurrency.USD, owner));
    }
}
