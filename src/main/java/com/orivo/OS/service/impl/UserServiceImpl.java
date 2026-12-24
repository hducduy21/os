package com.orivo.OS.service.impl;

import com.orivo.OS.service.AppTime;
import com.orivo.OS.dto.request.NotificationPreferenceRequest;
import com.orivo.OS.dto.request.PrivacyPolicyConsentRequest;
import com.orivo.OS.dto.request.UpdateProfileRequest;
import com.orivo.OS.dto.response.NotificationPreferenceResponse;
import com.orivo.OS.dto.response.SignerInfoResponse;
import com.orivo.OS.dto.response.UserProfileResponse;
import com.orivo.OS.entity.NotificationPreference;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.NotificationPreferenceRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.CustomerCountries;
import com.orivo.OS.service.FileTypeSniffer;
import com.orivo.OS.service.StorageService;
import com.orivo.OS.service.StorageService.StoredObject;
import com.orivo.OS.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * Implementation of {@link UserService} for user profile and preference management.
 *
 * @author Claude Code
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class UserServiceImpl implements UserService {

    private static final long MAX_AVATAR_SIZE = 5 * 1024 * 1024L; // 5 MB
    private static final Set<FileTypeSniffer.DetectedType> ALLOWED_AVATAR_TYPES =
            EnumSet.of(FileTypeSniffer.DetectedType.PNG, FileTypeSniffer.DetectedType.JPEG);
    private static final String AVATAR_KEY_PREFIX = "users/avts/";

    private final UserRepository userRepository;
    private final NotificationPreferenceRepository notificationPreferenceRepository;
    private final StorageService storageService;

    /**
     * Returns the profile of the currently authenticated user.
     *
     * @return user profile response
     */
    @Override
    public UserProfileResponse getMyProfile() {
        log.info("getMyProfile - start");
        User user = getAuthenticatedUser();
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
        if (request.getCountry() != null) {
            applyCountry(user, CustomerCountries.parse(request.getCountry(), user.getCountry()));
        }
        User saved = userRepository.save(user);
        log.info("updateProfile - end");
        return toProfileResponse(saved);
    }

    /**
     * Sets the country of the user. It affects new projects only (US-126): language, projects, invoices and documents
     * stay as they are. The first choice of an account created through Google also confirms the country and, unless
     * the user has already chosen a language, sets the email language like a registration with that country.
     */
    private void applyCountry(User user, CustomerCountry country) {
        user.setCountry(country);
        if (user.isCountryConfirmed()) {
            return;
        }
        user.setCountryConfirmed(true);
        notificationPreferenceRepository.findByUser(user)
                .filter(NotificationPreference::isEmailLanguageFromCountry)
                .ifPresent(pref -> {
                    pref.setEmailLanguage(country.defaultEmailLanguage());
                    pref.setEmailLanguageFromCountry(false);
                    notificationPreferenceRepository.save(pref);
                });
        log.info("applyCountry - country confirmed: userId={}", user.getId());
    }

    /**
     * Returns the notification preferences of the currently authenticated user (customer or admin). A user
     * without a preference row gets the defaults (all categories on except product updates, {@code vi}); nothing
     * is saved (US-50, SD-epic-5 §4.4).
     *
     * @return notification preference response
     */
    @Override
    @Transactional(readOnly = true)
    public NotificationPreferenceResponse getNotificationPreferences() {
        log.info("getNotificationPreferences - start");
        User user = getCurrentUser();
        NotificationPreference pref = notificationPreferenceRepository.findByUser(user)
                .orElseGet(() -> NotificationPreference.builder().user(user).build());
        NotificationPreferenceResponse response = toPreferenceResponse(pref);
        log.info("getNotificationPreferences - end");
        return response;
    }

    /**
     * Updates the notification preferences of the currently authenticated user (own row only). The booleans are
     * a full overwrite; {@code emailLanguage} and {@code teamMessagesEmail} (US-57) null keep the stored value
     * (the request DTO already rejected any language other than {@code vi}/{@code en}); a new row starts with chat
     * emails on. A user without a preference row gets one created (US-50).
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
                .orElseGet(() -> NotificationPreference.builder().user(user).build());
        pref.setStageChanges(request.isStageChanges());
        pref.setStageChangesEmail(request.isStageChangesEmail());
        pref.setPaymentReceipts(request.isPaymentReceipts());
        pref.setPaymentReceiptsEmail(request.isPaymentReceiptsEmail());
        pref.setTeamMessages(request.isTeamMessages());
        if (request.getTeamMessagesEmail() != null) {
            pref.setTeamMessagesEmail(request.getTeamMessagesEmail());
        }
        pref.setProductUpdates(request.isProductUpdates());
        pref.setProductUpdatesEmail(request.isProductUpdatesEmail());
        if (request.getEmailLanguage() != null) {
            pref.setEmailLanguage(EmailLanguage.fromCode(request.getEmailLanguage())
                    .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_ERROR)));
            pref.setEmailLanguageFromCountry(false);
        }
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
        boolean accepted = Boolean.TRUE.equals(request.getAccepted());
        user.setPrivacyPolicyAccepted(accepted);
        user.setPrivacyPolicyAcceptedAt(accepted ? AppTime.nowUtc() : null);
        User saved = userRepository.save(user);
        log.info("updatePrivacyPolicyConsent - end");
        return toProfileResponse(saved);
    }

    /**
     * Uploads and stores the avatar image of the currently authenticated user, replacing any
     * previously stored avatar (US-12). The real type is detected from the file's magic bytes and must
     * be PNG or JPEG and equal to the declared {@code Content-Type}; the object is stored at
     * {@code users/avts/<userId>.png|.jpg} with the detected content type. When the previous avatar
     * used a different key (e.g. {@code .png} -> {@code .jpg}) the old object is deleted after the
     * new one is stored; a failed delete is logged and does not fail the upload.
     *
     * @param file the avatar image (PNG or JPG, max 5 MB)
     * @return updated user profile response with the new avatar URL
     */
    @Override
    @Transactional
    public UserProfileResponse uploadAvatar(MultipartFile file) {
        log.info("uploadAvatar - start");
        FileTypeSniffer.DetectedType type = validateAvatar(file);
        User user = getCurrentUser();
        String key = AVATAR_KEY_PREFIX + user.getId() + type.extension();
        String previousKey = user.getAvatarKey();
        try {
            storageService.uploadWithKey(file, key, type.mimeType());
        } catch (IOException e) {
            log.error("uploadAvatar - failed to upload file for userId={}", user.getId(), e);
            throw new AppException(ErrorCode.FILE_UPLOAD_FAILED);
        }
        user.setAvatarKey(key);
        User saved = userRepository.save(user);
        deletePreviousAvatar(previousKey, key);
        log.info("uploadAvatar - end: key={}", key);
        return toProfileResponse(saved);
    }

    private void deletePreviousAvatar(String previousKey, String newKey) {
        if (previousKey == null || previousKey.equals(newKey)) {
            return;
        }
        try {
            storageService.delete(previousKey);
        } catch (RuntimeException e) {
            log.warn("uploadAvatar - failed to delete previous avatar object: key={}", previousKey, e);
        }
    }

    /**
     * Returns the raw avatar image bytes and content type for the given user, for direct
     * display (e.g. an {@code <img>} tag pointed at the avatar endpoint).
     *
     * @param userId the ID of the user whose avatar is requested
     * @return the avatar's raw bytes and content type
     */
    @Override
    public StoredObject getAvatar(UUID userId) {
        log.info("getAvatar - start: userId={}", userId);
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        if (user.getAvatarKey() == null) {
            throw new AppException(ErrorCode.AVATAR_NOT_FOUND);
        }
        StoredObject avatar = storageService.getObject(user.getAvatarKey());
        log.info("getAvatar - end: userId={}", userId);
        return avatar;
    }

    /**
     * Checks the avatar part: present, size first ({@code AVATAR_TOO_LARGE}), then the type detected
     * from its bytes must be PNG or JPEG and equal the declared type, else {@code INVALID_AVATAR_FILE_TYPE}.
     *
     * @param file the uploaded part
     * @return the detected type, used for the key extension and stored content type
     */
    private FileTypeSniffer.DetectedType validateAvatar(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new AppException(ErrorCode.NO_FILES_PROVIDED);
        }
        if (file.getSize() > MAX_AVATAR_SIZE) {
            throw new AppException(ErrorCode.AVATAR_TOO_LARGE);
        }
        FileTypeSniffer.DetectedType detected = detectAvatarType(file);
        if (detected == null || !ALLOWED_AVATAR_TYPES.contains(detected)
                || !FileTypeSniffer.matchesDeclared(file.getContentType(), detected)) {
            log.warn("validateAvatar - rejected avatar: detected={}", detected);
            throw new AppException(ErrorCode.INVALID_AVATAR_FILE_TYPE);
        }
        return detected;
    }

    private FileTypeSniffer.DetectedType detectAvatarType(MultipartFile file) {
        try {
            return FileTypeSniffer.detect(file).orElse(null);
        } catch (IOException e) {
            log.error("detectAvatarType - failed to read the uploaded avatar", e);
            throw new AppException(ErrorCode.FILE_UPLOAD_FAILED);
        }
    }

    private UserProfileResponse toProfileResponse(User user) {
        int hue = user.getAvatarHue() != null ? user.getAvatarHue()
                : (int) (Math.abs(user.getEmail().hashCode()) % 360);
        String avatarUrl = user.getAvatarKey() != null ? storageService.getPublicUrl(user.getAvatarKey()) : null;
        return UserProfileResponse.builder()
                .id(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .phone(user.getPhone())
                .companyName(user.getCompanyName())
                .displayTitle(user.getDisplayTitle())
                .role(user.getRole())
                .country(user.getCountry())
                .countryConfirmed(user.isCountryConfirmed())
                .avatarHue(hue)
                .avatarUrl(avatarUrl)
                .privacyPolicyAccepted(user.isPrivacyPolicyAccepted())
                .privacyPolicyAcceptedAt(AppTime.toInstant(user.getPrivacyPolicyAcceptedAt()))
                .createdAt(AppTime.toInstant(user.getCreatedAt()))
                .signerInfo(SignerInfoResponse.from(user.getSignerInfo()))
                .build();
    }

    private NotificationPreferenceResponse toPreferenceResponse(NotificationPreference pref) {
        return NotificationPreferenceResponse.builder()
                .stageChanges(pref.isStageChanges())
                .stageChangesEmail(pref.isStageChangesEmail())
                .paymentReceipts(pref.isPaymentReceipts())
                .paymentReceiptsEmail(pref.isPaymentReceiptsEmail())
                .teamMessages(pref.isTeamMessages())
                .teamMessagesEmail(pref.isTeamMessagesEmail())
                .productUpdates(pref.isProductUpdates())
                .productUpdatesEmail(pref.isProductUpdatesEmail())
                .emailLanguage((pref.getEmailLanguage() == null ? EmailLanguage.DEFAULT : pref.getEmailLanguage()).code())
                .build();
    }

    /**
     * Read-only access to the caller (BUG-045): reuses the {@link User} already loaded by the access-token
     * filter for this request (the authentication principal) instead of a second by-email query; falls back
     * to {@link #getCurrentUser()} when the principal is not a {@link User}. The returned entity is detached:
     * use it only for reads, never for updates.
     */
    private User getAuthenticatedUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof User user) {
            return user;
        }
        return getCurrentUser();
    }

    private User getCurrentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
    }
}
