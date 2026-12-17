package com.orivo.OS.service;

import com.orivo.OS.repository.NotificationPreferenceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Decides which preferences apply to a recipient (SD-epic-5 §4.1, US-45 AC1/AC2): the stored row, or
 * {@link EffectiveNotificationPreferences#DEFAULTS} when the user has none (the event never fails for a missing row).
 * Joins the caller's transaction.
 *
 * @author Claude Code
 */
@Component
@RequiredArgsConstructor
public class NotificationPreferencePolicy {

    private final NotificationPreferenceRepository preferenceRepository;

    /**
     * Returns the effective preferences of a user.
     *
     * @param userId the user id
     * @return the stored preferences, or the defaults when there is no row
     */
    public EffectiveNotificationPreferences of(UUID userId) {
        return preferenceRepository.findByUserId(userId)
                .map(EffectiveNotificationPreferences::from)
                .orElse(EffectiveNotificationPreferences.DEFAULTS);
    }
}
