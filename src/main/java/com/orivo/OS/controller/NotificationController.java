package com.orivo.OS.controller;

import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.NotificationResponse;
import com.orivo.OS.dto.response.NotificationUnreadCountResponse;
import com.orivo.OS.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * REST controller for managing in-app notifications.
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
@Slf4j
public class NotificationController {

    private final NotificationService notificationService;

    /**
     * Returns all notifications for the currently authenticated user.
     *
     * @return list of notification responses wrapped in ApiResponse
     */
    @GetMapping
    public ResponseEntity<ApiResponse<List<NotificationResponse>>> getMyNotifications() {
        log.info("getMyNotifications - start");
        List<NotificationResponse> notifications = notificationService.getMyNotifications();
        log.info("getMyNotifications - end");
        return ResponseEntity.ok(ApiResponse.success(notifications, "Notifications retrieved successfully"));
    }

    /**
     * Returns the number of unread notifications of the current user (US-45).
     *
     * @return the unread count wrapped in ApiResponse
     */
    @GetMapping("/unread-count")
    public ResponseEntity<ApiResponse<NotificationUnreadCountResponse>> getMyUnreadCount() {
        log.info("getMyUnreadCount - start");
        long count = notificationService.countMyUnread();
        log.info("getMyUnreadCount - end");
        return ResponseEntity.ok(ApiResponse.success(
                NotificationUnreadCountResponse.builder().count(count).build(), "Unread count retrieved successfully"));
    }

    /**
     * Marks a specific notification as read.
     *
     * @param id the notification ID
     * @return the updated notification response wrapped in ApiResponse
     */
    @PatchMapping("/{id}/read")
    @PreAuthorize("@resourceAccess.isNotificationOwner(#id, authentication)")
    public ResponseEntity<ApiResponse<NotificationResponse>> markAsRead(@PathVariable UUID id) {
        log.info("markAsRead - start");
        NotificationResponse notification = notificationService.markAsRead(id);
        log.info("markAsRead - end");
        return ResponseEntity.ok(ApiResponse.success(notification, "Notification marked as read"));
    }

    /**
     * Marks all notifications for the current user as read.
     *
     * @return success response with no payload
     */
    @PatchMapping("/read-all")
    public ResponseEntity<ApiResponse<Void>> markAllAsRead() {
        log.info("markAllAsRead - start");
        notificationService.markAllAsRead();
        log.info("markAllAsRead - end");
        return ResponseEntity.ok(ApiResponse.success(null, "All notifications marked as read"));
    }
}
