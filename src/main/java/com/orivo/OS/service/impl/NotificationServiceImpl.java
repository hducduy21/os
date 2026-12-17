package com.orivo.OS.service.impl;

import com.orivo.OS.service.AppTime;
import com.orivo.OS.dto.response.NotificationResponse;
import com.orivo.OS.entity.Notification;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.NotificationKind;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.NotificationRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.UUID;

/**
 * Implementation of {@link NotificationService} for managing in-app notifications.
 *
 * @author Claude Code
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationServiceImpl implements NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;

    /**
     * Retrieves all notifications for the currently authenticated user, newest first.
     *
     * @return list of notification responses
     */
    @Override
    public List<NotificationResponse> getMyNotifications() {
        log.info("getMyNotifications - start");
        User user = getCurrentUser();
        List<NotificationResponse> result = notificationRepository
                .findByUserOrderByCreatedAtDesc(user)
                .stream()
                .map(this::toResponse)
                .toList();
        log.info("getMyNotifications - end");
        return result;
    }

    /**
     * Counts the unread notifications of the currently authenticated user (own rows only).
     *
     * @return the unread count
     */
    @Override
    @Transactional(readOnly = true)
    public long countMyUnread() {
        log.info("countMyUnread - start");
        User user = getCurrentUser();
        long count = notificationRepository.countByUserAndReadFalse(user);
        log.info("countMyUnread - end");
        return count;
    }

    /**
     * Marks a specific notification as read for the currently authenticated user.
     *
     * @param id the notification ID
     * @return the updated notification response
     */
    @Override
    @Transactional
    public NotificationResponse markAsRead(UUID id) {
        log.info("markAsRead - start");
        Notification notification = notificationRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.NOTIFICATION_NOT_FOUND));
        notification.setRead(true);
        Notification saved = notificationRepository.save(notification);
        log.info("markAsRead - end");
        return toResponse(saved);
    }

    /**
     * Marks all notifications for the currently authenticated user as read.
     */
    @Override
    @Transactional
    public void markAllAsRead() {
        log.info("markAllAsRead - start");
        User user = getCurrentUser();
        List<Notification> unread = notificationRepository.findByUserAndReadFalse(user);
        unread.forEach(n -> n.setRead(true));
        notificationRepository.saveAll(unread);
        log.info("markAllAsRead - end");
    }

    /**
     * Creates and persists a new notification for the given user.
     *
     * @param user        the recipient user
     * @param title       notification title
     * @param body        notification body text
     * @param kind        notification category
     * @param projectName optional denormalised project name for display
     * @deprecated since US-45 (epic-5): bypasses preferences, dedup and the after-commit rule. No producer calls
     *             it; publish a {@link com.orivo.OS.dto.event.NotificationEvent} built by
     *             {@link com.orivo.OS.service.NotificationEvents} instead. Kept for binary compatibility only.
     */
    @Deprecated
    @Override
    @Transactional
    public void createNotification(User user, String title, String body, NotificationKind kind, String projectName) {
        createNotification(user, title, body, kind, projectName, null);
    }

    /**
     * Creates and persists a new notification linked to a project.
     *
     * @param user        the recipient user
     * @param title       notification title
     * @param body        notification body text
     * @param kind        notification category
     * @param projectName optional denormalised project name for display
     * @param projectId   optional id of the project the notification refers to
     * @deprecated since US-45 (epic-5): bypasses preferences, dedup and the after-commit rule. No producer calls
     *             it; publish a {@link com.orivo.OS.dto.event.NotificationEvent} built by
     *             {@link com.orivo.OS.service.NotificationEvents} instead. Kept for binary compatibility only.
     */
    @Deprecated
    @Override
    @Transactional
    public void createNotification(User user, String title, String body, NotificationKind kind, String projectName,
                                   UUID projectId) {
        log.info("createNotification - start");
        Notification notification = Notification.builder()
                .user(user)
                .title(title)
                .body(body)
                .kind(kind)
                .projectName(projectName)
                .projectId(projectId)
                .read(false)
                .build();
        notificationRepository.save(notification);
        log.info("createNotification - end");
    }

    /**
     * Maps a notification row to its response; rows created before epic-5 have null event fields.
     *
     * @param notification the row
     * @return the response
     */
    NotificationResponse toResponse(Notification notification) {
        return NotificationResponse.builder()
                .id(notification.getId())
                .title(notification.getTitle())
                .body(notification.getBody())
                .kind(notification.getKind())
                .projectName(notification.getProjectName())
                .projectId(notification.getProjectId())
                .type(notification.type())
                .params(notification.getParams() == null ? null : new LinkedHashMap<>(notification.getParams()))
                .invoiceId(notification.getInvoiceId())
                .projectCode(notification.getProjectCode())
                .customerName(notification.getCustomerName())
                .read(notification.isRead())
                .createdAt(AppTime.toInstant(notification.getCreatedAt()))
                .build();
    }

    private User getCurrentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
    }
}
