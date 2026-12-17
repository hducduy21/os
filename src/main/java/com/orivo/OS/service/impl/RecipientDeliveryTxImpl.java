package com.orivo.OS.service.impl;

import com.orivo.OS.config.MailDeliveryGate;
import com.orivo.OS.entity.EmailOutbox;
import com.orivo.OS.entity.Notification;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.repository.EmailOutboxRepository;
import com.orivo.OS.repository.NotificationRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.DeliveryOutcome;
import com.orivo.OS.service.EffectiveNotificationPreferences;
import com.orivo.OS.service.EmailTemplateRenderer;
import com.orivo.OS.service.NotificationContentRenderer;
import com.orivo.OS.service.NotificationDelivery;
import com.orivo.OS.service.NotificationFormat;
import com.orivo.OS.service.NotificationPreferencePolicy;
import com.orivo.OS.service.NotificationSubject;
import com.orivo.OS.service.RecipientDeliveryTx;
import com.orivo.OS.service.RenderedEmail;
import com.orivo.OS.service.RenderedNotification;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Optional;
import java.util.UUID;

/**
 * Default {@link RecipientDeliveryTx}: {@code REQUIRES_NEW} per recipient (SD-epic-5 §4.1). Preferences (no row ->
 * defaults), text rendered once in the recipient's language, then two independent channels, each with its own
 * dedup check on {@code TYPE:dedupScope}:
 * <ul>
 *   <li>in-app: toggle on -> one {@code notifications} row;</li>
 *   <li>email (US-51-BE-2): toggle on, {@link MailDeliveryGate} open and the recipient (re-read) ACTIVE with an
 *       email address -> one {@code email_outbox} row (PENDING) with the rendered subject/text/HTML.</li>
 * </ul>
 * Rows are flushed inside the transaction, so a concurrent duplicate fails here on the unique index and the
 * dispatcher treats it as a duplicate. Logs carry ids and types only.
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecipientDeliveryTxImpl implements RecipientDeliveryTx {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final NotificationPreferencePolicy preferencePolicy;
    private final NotificationContentRenderer renderer;
    private final EmailOutboxRepository emailOutboxRepository;
    private final EmailTemplateRenderer emailRenderer;
    private final MailDeliveryGate mailGate;

    /** Result of one channel. */
    private enum ChannelResult { CREATED, DUPLICATE, SKIPPED }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public DeliveryOutcome deliver(NotificationDelivery delivery) {
        NotificationType type = delivery.type();
        UUID userId = delivery.recipient().userId();
        log.info("deliver - start: event={} type={} user={}", delivery.event().eventId(), type, userId);
        EffectiveNotificationPreferences prefs = preferencePolicy.of(userId);
        boolean inAppWanted = prefs.allowsInApp(type.category());
        // CR types and in-app-only events never email (SD-epic-4 §8), whatever the preferences say
        boolean emailWanted = prefs.allowsEmail(type.category()) && mailGate.isEnabled()
                && type.emailEnabled() && !delivery.event().inAppOnly();
        if (!inAppWanted && !emailWanted) {
            log.info("deliver - end: type={} user={} channels off", type, userId);
            return DeliveryOutcome.SKIPPED_BY_PREFERENCE;
        }
        RenderedNotification text = renderer.render(type, prefs.language(), delivery.event().params(),
                delivery.subject());
        ChannelResult inApp = inAppWanted ? deliverInApp(delivery, text) : ChannelResult.SKIPPED;
        ChannelResult email = emailWanted ? enqueueEmail(delivery, prefs.language(), text) : ChannelResult.SKIPPED;
        DeliveryOutcome outcome = outcomeOf(inApp, email);
        log.info("deliver - end: type={} user={} inApp={} email={}", type, userId, inApp, email);
        return outcome;
    }

    private ChannelResult deliverInApp(NotificationDelivery delivery, RenderedNotification text) {
        UUID userId = delivery.recipient().userId();
        String dedupKey = delivery.dedupKey();
        if (notificationRepository.existsByUserIdAndDedupKey(userId, dedupKey)) {
            return ChannelResult.DUPLICATE;
        }
        NotificationSubject subject = delivery.subject();
        Notification notification = Notification.builder()
                .user(userRepository.getReferenceById(userId))
                .title(text.title())
                .body(text.body())
                .kind(delivery.type().kind())
                .projectId(subject.projectId())
                .projectName(NotificationFormat.truncate(subject.projectName(), NotificationFormat.NAME_MAX))
                .projectCode(NotificationFormat.truncate(subject.projectCode(), NotificationFormat.CODE_MAX))
                .customerName(NotificationFormat.truncate(subject.customerName(), NotificationFormat.NAME_MAX))
                .invoiceId(delivery.event().invoiceId())
                .params(delivery.event().params().isEmpty() ? null : new LinkedHashMap<>(delivery.event().params()))
                .dedupKey(dedupKey)
                .read(false)
                .build();
        notification.setType(delivery.type());
        Notification saved = notificationRepository.saveAndFlush(notification);
        log.info("deliverInApp - created: type={} user={} notification={}", delivery.type(), userId, saved.getId());
        return ChannelResult.CREATED;
    }

    private ChannelResult enqueueEmail(NotificationDelivery delivery, EmailLanguage language,
                                       RenderedNotification text) {
        UUID userId = delivery.recipient().userId();
        // fresh read inside this tx: the status may have changed since the recipients were resolved
        Optional<User> user = userRepository.findById(userId);
        if (user.isEmpty() || user.get().getStatus() != UserStatus.ACTIVE
                || user.get().getEmail() == null || user.get().getEmail().isBlank()) {
            log.info("enqueueEmail - skipped: type={} user={} not an active recipient", delivery.type(), userId);
            return ChannelResult.SKIPPED;
        }
        String dedupKey = delivery.dedupKey();
        if (emailOutboxRepository.existsByRecipientUserIdAndDedupKey(userId, dedupKey)) {
            return ChannelResult.DUPLICATE;
        }
        NotificationSubject subject = delivery.subject();
        String name = user.get().getFullName() != null ? user.get().getFullName() : delivery.recipient().fullName();
        RenderedEmail email = emailRenderer.render(delivery.type(), language, delivery.event().params(), subject,
                name, text);
        EmailOutbox row = EmailOutbox.builder()
                .recipientUserId(userId)
                .toEmail(user.get().getEmail().trim())
                .language(language.code())
                .notificationType(delivery.type().name())
                .dedupKey(dedupKey)
                .invoiceId(delivery.event().invoiceId())
                .projectId(subject.projectId())
                .subject(email.subject())
                .bodyText(email.bodyText())
                .bodyHtml(email.bodyHtml())
                .nextAttemptAt(AppTime.nowUtc())
                .build();
        EmailOutbox saved = emailOutboxRepository.saveAndFlush(row);
        log.info("enqueueEmail - queued: type={} user={} outbox={}", delivery.type(), userId, saved.getId());
        return ChannelResult.CREATED;
    }

    private static DeliveryOutcome outcomeOf(ChannelResult inApp, ChannelResult email) {
        if (inApp == ChannelResult.CREATED || email == ChannelResult.CREATED) {
            return DeliveryOutcome.CREATED;
        }
        if (inApp == ChannelResult.DUPLICATE || email == ChannelResult.DUPLICATE) {
            return DeliveryOutcome.DUPLICATE;
        }
        return DeliveryOutcome.SKIPPED_BY_PREFERENCE;
    }
}
