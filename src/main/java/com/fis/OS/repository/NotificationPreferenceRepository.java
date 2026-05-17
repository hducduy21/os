package com.fis.OS.repository;

import com.fis.OS.entity.NotificationPreference;
import com.fis.OS.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Repository for {@link NotificationPreference} persistence operations.
 *
 * @author Claude Code
 */
public interface NotificationPreferenceRepository extends JpaRepository<NotificationPreference, Long> {

    /**
     * Finds the notification preference record for the given user.
     *
     * @param user the user
     * @return an Optional containing the preference if found
     */
    Optional<NotificationPreference> findByUser(User user);
}
