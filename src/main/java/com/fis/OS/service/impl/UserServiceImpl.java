package com.fis.OS.service.impl;

import com.fis.OS.dto.request.NotificationPreferenceRequest;
import com.fis.OS.dto.request.PrivacyPolicyConsentRequest;
import com.fis.OS.dto.request.UpdateProfileRequest;
import com.fis.OS.dto.response.NotificationPreferenceResponse;
import com.fis.OS.dto.response.UserProfileResponse;
import com.fis.OS.entity.NotificationPreference;
import com.fis.OS.entity.User;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.NotificationPreferenceRepository;
import com.fis.OS.repository.UserRepository;
import com.fis.OS.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Implementation of {@link UserService} for user profile and preference management.
 *
 * @author Claude Code
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final NotificationPreferenceRepository notificationPreferenceRepository;

    /**
     * Returns the profile of the currently authenticated user.
     *
     * @return user profile response
     */
    @Override
    public UserProfileResponse getMyProfile() {
        log.info("getMyProfile - start");
        User user = getCurrentUser();
        UserProfileResponse response = toProfileResponse(user);
        log.info("getMyProfile - end");
        return response;
    }

    /**
     * Updates the profile fields of the currently authenticated user.
     *
     * @param request fields to update
     * @return updated user profile response
     */
    @Override
    @Transactional
    public UserProfileResponse updateProfile(UpdateProfileRequest request) {
        log.info("updateProfile - start");
        User user = getCurrentUser();
        if (request.getFullName() != null) {
            user.setFullName(request.getFullName());
        }
        if (request.getPhone() != null) {
            user.setPhone(request.getPhone());
        }
        if (request.getCompanyName() != null) {
            user.setCompanyName(request.getCompanyName());
        }
        if (request.getDisplayTitle() != null) {
            user.setDisplayTitle(request.getDisplayTitle());
        }
        User saved = userRepository.save(user);
        log.info("updateProfile - end");
        return toProfileResponse(saved);
    }

    /**
     * Returns the notification preferences of the currently authenticated user.
     *
     * @return notification preference response
     */
    @Override
    public NotificationPreferenceResponse getNotificationPreferences() {
        log.info("getNotificationPreferences - start");
        User user = getCurrentUser();
        NotificationPreference pref = notificationPreferenceRepository.findByUser(user)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        NotificationPreferenceResponse response = toPreferenceResponse(pref);
        log.info("getNotificationPreferences - end");
        return response;
    }

    /**
     * Updates the notification preferences of the currently authenticated user.
     *
     * @param request the new preference values
     * @return updated notification preference response
     */
    @Override
    @Transactional
    public NotificationPreferenceResponse updateNotificationPreferences(NotificationPreferenceRequest request) {
        log.info("updateNotificationPreferences - start");
        User user = getCurrentUser();
        NotificationPreference pref = notificationPreferenceRepository.findByUser(user)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        pref.setProposalReady(request.isProposalReady());
        pref.setProposalReadyEmail(request.isProposalReadyEmail());
        pref.setStageChanges(request.isStageChanges());
        pref.setStageChangesEmail(request.isStageChangesEmail());
        pref.setPaymentReceipts(request.isPaymentReceipts());
        pref.setPaymentReceiptsEmail(request.isPaymentReceiptsEmail());
        pref.setTeamMessages(request.isTeamMessages());
        pref.setProductUpdates(request.isProductUpdates());
        pref.setProductUpdatesEmail(request.isProductUpdatesEmail());
        NotificationPreference saved = notificationPreferenceRepository.save(pref);
        log.info("updateNotificationPreferences - end");
        return toPreferenceResponse(saved);
    }

    /**
     * Accepts or withdraws the currently authenticated user's consent to the Personal Data
     * Processing Policy (Nghị định 13/2023/NĐ-CP). When withdrawn, the acceptance timestamp
     * is cleared.
     *
     * @param request whether consent is granted or withdrawn
     * @return updated user profile response reflecting the new consent state
     */
    @Override
    @Transactional
    public UserProfileResponse updatePrivacyPolicyConsent(PrivacyPolicyConsentRequest request) {
        log.info("updatePrivacyPolicyConsent - start");
        User user = getCurrentUser();
        user.setPrivacyPolicyAccepted(request.isAccepted());
        user.setPrivacyPolicyAcceptedAt(request.isAccepted() ? LocalDateTime.now() : null);
        User saved = userRepository.save(user);
        log.info("updatePrivacyPolicyConsent - end");
        return toProfileResponse(saved);
    }

    private UserProfileResponse toProfileResponse(User user) {
        int hue = user.getAvatarHue() != null ? user.getAvatarHue()
                : (int) (Math.abs(user.getEmail().hashCode()) % 360);
        return UserProfileResponse.builder()
                .id(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .phone(user.getPhone())
                .companyName(user.getCompanyName())
                .displayTitle(user.getDisplayTitle())
                .role(user.getRole())
                .avatarHue(hue)
                .privacyPolicyAccepted(user.isPrivacyPolicyAccepted())
                .privacyPolicyAcceptedAt(user.getPrivacyPolicyAcceptedAt())
                .createdAt(user.getCreatedAt())
                .build();
    }

    private NotificationPreferenceResponse toPreferenceResponse(NotificationPreference pref) {
        return NotificationPreferenceResponse.builder()
                .proposalReady(pref.isProposalReady())
                .proposalReadyEmail(pref.isProposalReadyEmail())
                .stageChanges(pref.isStageChanges())
                .stageChangesEmail(pref.isStageChangesEmail())
                .paymentReceipts(pref.isPaymentReceipts())
                .paymentReceiptsEmail(pref.isPaymentReceiptsEmail())
                .teamMessages(pref.isTeamMessages())
                .productUpdates(pref.isProductUpdates())
                .productUpdatesEmail(pref.isProductUpdatesEmail())
                .build();
    }

    private User getCurrentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
    }
}
