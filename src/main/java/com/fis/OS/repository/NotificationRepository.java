package com.fis.OS.repository;

import com.fis.OS.entity.Notification;
import com.fis.OS.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/**
 * Repository for {@link Notification} persistence operations.
 *
 * @author Claude Code
 */
public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    /**
     * Finds all notifications for a user ordered by creation time descending.
     *
     * @param user the user
     * @return list of notifications newest first
     */
    List<Notification> findByUserOrderByCreatedAtDesc(User user);

    /**
     * Finds all unread notifications for a user.
     *
     * @param user the user
     * @return list of unread notifications
     */
    List<Notification> findByUserAndReadFalse(User user);

    /**
     * Counts the number of unread notifications for a user.
     *
     * @param user the user
     * @return count of unread notifications
     */
    long countByUserAndReadFalse(User user);
}
