package com.fis.OS.service;

import com.fis.OS.dto.request.NotificationPreferenceRequest;
import com.fis.OS.dto.request.PrivacyPolicyConsentRequest;
import com.fis.OS.dto.request.UpdateProfileRequest;
import com.fis.OS.dto.response.NotificationPreferenceResponse;
import com.fis.OS.dto.response.UserProfileResponse;

/**
 * Service interface for user profile and notification preference management.
 *
 * @author Claude Code
 */
public interface UserService {

    /**
     * Returns the profile of the currently authenticated user.
     *
     * @return user profile response
     */
    UserProfileResponse getMyProfile();

    /**
     * Updates the profile fields of the currently authenticated user.
     *
     * @param request fields to update
     * @return updated user profile response
     */
    UserProfileResponse updateProfile(UpdateProfileRequest request);

    /**
     * Returns the notification preferences of the currently authenticated user.
     *
     * @return notification preference response
     */
    NotificationPreferenceResponse getNotificationPreferences();

    /**
     * Updates the notification preferences of the currently authenticated user.
     *
     * @param request the new preference values
     * @return updated notification preference response
     */
    NotificationPreferenceResponse updateNotificationPreferences(NotificationPreferenceRequest request);

    /**
     * Accepts or withdraws the currently authenticated user's consent to the Personal Data
     * Processing Policy (Nghị định 13/2023/NĐ-CP).
     *
     * @param request whether consent is granted ({@code true}) or withdrawn ({@code false})
     * @return updated user profile response reflecting the new consent state
     */
    UserProfileResponse updatePrivacyPolicyConsent(PrivacyPolicyConsentRequest request);
}
