package com.orivo.OS.service;

import com.orivo.OS.dto.response.NotificationResponse;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.NotificationKind;

import java.util.List;
import java.util.UUID;

/**
 * Service interface for managing in-app notifications.
 *
 * @author Claude Code
 */
public interface NotificationService {

    /**
     * Retrieves all notifications for the currently authenticated user, newest first.
     *
     * @return list of notification responses
     */
    List<NotificationResponse> getMyNotifications();

    /**
     * Counts the unread notifications of the currently authenticated user (own rows only).
     *
     * @return the unread count
     */
    long countMyUnread();

    /**
     * Marks a specific notification as read for the currently authenticated user.
     *
     * @param id the notification ID
     * @return the updated notification response
     */
    NotificationResponse markAsRead(UUID id);

    /**
     * Marks all notifications for the currently authenticated user as read.
     */
    void markAllAsRead();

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
    void createNotification(User user, String title, String body, NotificationKind kind, String projectName);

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
    void createNotification(User user, String title, String body, NotificationKind kind, String projectName,
                            UUID projectId);
}
