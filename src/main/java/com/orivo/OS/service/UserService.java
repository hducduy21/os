package com.orivo.OS.service;

import com.orivo.OS.dto.request.NotificationPreferenceRequest;
import com.orivo.OS.dto.request.PrivacyPolicyConsentRequest;
import com.orivo.OS.dto.request.UpdateProfileRequest;
import com.orivo.OS.dto.response.NotificationPreferenceResponse;
import com.orivo.OS.dto.response.UserProfileResponse;
import com.orivo.OS.service.StorageService.StoredObject;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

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

    /**
     * Uploads and stores the avatar image of the currently authenticated user, replacing any
     * previously stored avatar. The image is stored at the fixed key
     * {@code users/avts/<userId>.png}.
     *
     * @param file the avatar image (PNG or JPG, max 5 MB)
     * @return updated user profile response with the new avatar URL
     */
    UserProfileResponse uploadAvatar(MultipartFile file);

    /**
     * Returns the raw avatar image bytes and content type for the given user, for direct
     * display (e.g. an {@code <img>} tag pointed at the avatar endpoint).
     *
     * @param userId the ID of the user whose avatar is requested
     * @return the avatar's raw bytes and content type
     */
    StoredObject getAvatar(UUID userId);
}
