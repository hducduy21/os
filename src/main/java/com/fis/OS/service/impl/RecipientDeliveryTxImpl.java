package com.fis.OS.service.impl;

import com.fis.OS.entity.Notification;
import com.fis.OS.entity.enums.NotificationType;
import com.fis.OS.repository.NotificationRepository;
import com.fis.OS.repository.UserRepository;
import com.fis.OS.service.DeliveryOutcome;
import com.fis.OS.service.EffectiveNotificationPreferences;
import com.fis.OS.service.NotificationContentRenderer;
import com.fis.OS.service.NotificationDelivery;
import com.fis.OS.service.NotificationFormat;
import com.fis.OS.service.NotificationPreferencePolicy;
import com.fis.OS.service.NotificationSubject;
import com.fis.OS.service.RecipientDeliveryTx;
import com.fis.OS.service.RenderedNotification;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.UUID;

/**
 * Default {@link RecipientDeliveryTx}: {@code REQUIRES_NEW} per recipient; preference check (no row -> defaults),
 * dedup by {@code (user, dedup_key)}, text rendered in the recipient's language, then one {@code notifications}
 * insert flushed inside the transaction (a concurrent duplicate fails here on {@code ux_notifications_user_dedup}).
 * In-app only; the email outbox is added by US-51-BE-2 next to the in-app branch, with its own dedup check.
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
        if (!prefs.allowsInApp(type.category())) {
            log.info("deliver - end: type={} user={} in-app off", type, userId);
            return DeliveryOutcome.SKIPPED_BY_PREFERENCE;
        }
        String dedupKey = delivery.dedupKey();
        if (notificationRepository.existsByUserIdAndDedupKey(userId, dedupKey)) {
            log.info("deliver - end: type={} user={} duplicate", type, userId);
            return DeliveryOutcome.DUPLICATE;
        }
        NotificationSubject subject = delivery.subject();
        RenderedNotification text = renderer.render(type, prefs.language(), delivery.event().params(), subject);
        Notification notification = Notification.builder()
                .user(userRepository.getReferenceById(userId))
                .title(text.title())
                .body(text.body())
                .kind(type.kind())
                .projectId(subject.projectId())
                .projectName(NotificationFormat.truncate(subject.projectName(), NotificationFormat.NAME_MAX))
                .projectCode(NotificationFormat.truncate(subject.projectCode(), NotificationFormat.CODE_MAX))
                .customerName(NotificationFormat.truncate(subject.customerName(), NotificationFormat.NAME_MAX))
                .invoiceId(delivery.event().invoiceId())
                .params(delivery.event().params().isEmpty() ? null : new LinkedHashMap<>(delivery.event().params()))
                .dedupKey(dedupKey)
                .read(false)
                .build();
        notification.setType(type);
        Notification saved = notificationRepository.saveAndFlush(notification);
        log.info("deliver - end: type={} user={} notification={}", type, userId, saved.getId());
        return DeliveryOutcome.CREATED;
    }
}
