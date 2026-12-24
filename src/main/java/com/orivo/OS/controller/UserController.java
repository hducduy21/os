package com.orivo.OS.controller;

import com.orivo.OS.dto.request.NotificationPreferenceRequest;
import com.orivo.OS.dto.request.PrivacyPolicyConsentRequest;
import com.orivo.OS.dto.request.UpdateProfileRequest;
import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.NotificationPreferenceResponse;
import com.orivo.OS.dto.response.UserProfileResponse;
import com.orivo.OS.service.StorageService.StoredObject;
import com.orivo.OS.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

/**
 * REST controller for user profile and notification preference management.
 *
 * @author Claude Code
 */
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
@Slf4j
public class UserController {

    private final UserService userService;

    /**
     * Returns the profile of the currently authenticated user.
     *
     * @return user profile response wrapped in ApiResponse
     */
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<UserProfileResponse>> getMyProfile() {
        log.info("getMyProfile - start");
        UserProfileResponse profile = userService.getMyProfile();
        log.info("getMyProfile - end");
        return ResponseEntity.ok(ApiResponse.success(profile, "Profile retrieved successfully"));
    }

    /**
     * Updates the profile of the currently authenticated user. Partial under both PUT and PATCH: null fields are kept.
     *
     * @param request fields to update
     * @return updated user profile response wrapped in ApiResponse
     */
    @RequestMapping(path = "/me", method = {RequestMethod.PUT, RequestMethod.PATCH})
    public ResponseEntity<ApiResponse<UserProfileResponse>> updateProfile(
            @Valid @RequestBody UpdateProfileRequest request) {
        log.info("updateProfile - start");
        UserProfileResponse profile = userService.updateProfile(request);
        log.info("updateProfile - end");
        return ResponseEntity.ok(ApiResponse.success(profile, "Profile updated successfully"));
    }

    /**
     * Returns the notification preferences of the currently authenticated user.
     *
     * @return notification preference response wrapped in ApiResponse
     */
    @GetMapping("/me/notification-preferences")
    public ResponseEntity<ApiResponse<NotificationPreferenceResponse>> getNotificationPreferences() {
        log.info("getNotificationPreferences - start");
        NotificationPreferenceResponse prefs = userService.getNotificationPreferences();
        log.info("getNotificationPreferences - end");
        return ResponseEntity.ok(ApiResponse.success(prefs, "Preferences retrieved successfully"));
    }

    /**
     * Updates the notification preferences of the currently authenticated user.
     *
     * @param request the new preference values
     * @return updated notification preference response wrapped in ApiResponse
     */
    @PutMapping("/me/notification-preferences")
    public ResponseEntity<ApiResponse<NotificationPreferenceResponse>> updateNotificationPreferences(
            @Valid @RequestBody NotificationPreferenceRequest request) {
        log.info("updateNotificationPreferences - start");
        NotificationPreferenceResponse prefs = userService.updateNotificationPreferences(request);
        log.info("updateNotificationPreferences - end");
        return ResponseEntity.ok(ApiResponse.success(prefs, "Preferences updated successfully"));
    }

    /**
     * Accepts or withdraws the currently authenticated user's consent to the Personal Data
     * Processing Policy (Nghị định 13/2023/NĐ-CP).
     *
     * @param request {@code {"accepted": true}} to consent, {@code {"accepted": false}} to withdraw
     * @return updated user profile reflecting the new consent state
     */
    @PatchMapping("/me/privacy-policy-consent")
    public ResponseEntity<ApiResponse<UserProfileResponse>> updatePrivacyPolicyConsent(
            @Valid @RequestBody PrivacyPolicyConsentRequest request) {
        log.info("updatePrivacyPolicyConsent - start");
        UserProfileResponse profile = userService.updatePrivacyPolicyConsent(request);
        log.info("updatePrivacyPolicyConsent - end");
        return ResponseEntity.ok(ApiResponse.success(profile, "Privacy policy consent updated successfully"));
    }

    /**
     * Uploads the avatar image of the currently authenticated user, replacing any previously
     * stored avatar. The image is stored in R2 under {@code users/avts/<userId>.png}.
     *
     * @param file the avatar image (PNG or JPG, max 5 MB), sent as multipart part {@code file}
     * @return updated user profile response with the new avatar URL
     */
    @PostMapping(value = "/me/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<UserProfileResponse>> uploadAvatar(
            @RequestPart("file") MultipartFile file) {
        log.info("uploadAvatar - start");
        UserProfileResponse profile = userService.uploadAvatar(file);
        log.info("uploadAvatar - end");
        return ResponseEntity.ok(ApiResponse.success(profile, "Avatar uploaded successfully"));
    }

    /**
     * Returns the raw avatar image of the given user, for direct display (e.g. an
     * {@code <img>} tag pointed at this endpoint).
     *
     * @param id the ID of the user whose avatar is requested
     * @return the avatar image bytes with the matching {@code Content-Type}
     */
    @GetMapping("/{id}/avatar")
    public ResponseEntity<byte[]> getAvatar(@PathVariable UUID id) {
        log.info("getAvatar - start");
        StoredObject avatar = userService.getAvatar(id);
        log.info("getAvatar - end");
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(avatar.contentType()))
                .body(avatar.content());
    }
}
