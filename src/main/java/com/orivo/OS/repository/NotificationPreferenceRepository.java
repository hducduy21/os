package com.orivo.OS.repository;

import com.orivo.OS.entity.NotificationPreference;
import com.orivo.OS.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Repository for {@link NotificationPreference} persistence operations.
 *
 * @author Claude Code
 */
public interface NotificationPreferenceRepository extends JpaRepository<NotificationPreference, UUID> {

    /**
     * Finds the notification preference record for the given user.
     *
     * @param user the user
     * @return an Optional containing the preference if found
     */
    Optional<NotificationPreference> findByUser(User user);

    /**
     * Finds the notification preference record of the user with the given id.
     *
     * @param userId the user id
     * @return an Optional containing the preference if found
     */
    Optional<NotificationPreference> findByUserId(UUID userId);
}
