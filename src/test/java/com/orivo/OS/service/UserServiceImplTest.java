package com.orivo.OS.service;

import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.dto.request.NotificationPreferenceRequest;
import com.orivo.OS.dto.request.UpdateProfileRequest;
import com.orivo.OS.dto.response.NotificationPreferenceResponse;
import com.orivo.OS.dto.response.UserProfileResponse;
import com.orivo.OS.entity.NotificationPreference;
import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.SignerIdType;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.NotificationPreferenceRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.impl.UserServiceImpl;
import com.orivo.OS.support.JvmZone;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link UserServiceImpl}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private NotificationPreferenceRepository notificationPreferenceRepository;

    @Mock
    private StorageService storageService;

    @InjectMocks
    private UserServiceImpl userService;

    private static final String EMAIL = "user@example.com";

    @BeforeEach
    void setUpSecurityContext() {
        var auth = new UsernamePasswordAuthenticationToken(EMAIL, null, Collections.emptyList());
        var ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(auth);
        SecurityContextHolder.setContext(ctx);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    // -------------------------------------------------------------------------
    // getMyProfile
    // -------------------------------------------------------------------------

    @Test
    void getMyProfile_authenticatedUser_returnsProfile() {
        User user = buildUser();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));

        UserProfileResponse response = userService.getMyProfile();

        assertThat(response.getEmail()).isEqualTo(EMAIL);
        assertThat(response.getFullName()).isEqualTo("Test User");
        assertThat(response.getRole()).isEqualTo(Role.CUSTOMER);
    }

    @Test
    void getMyProfile_userNotFound_throwsUserNotFound() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getMyProfile())
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.USER_NOT_FOUND);
    }

    @Test
    void getMyProfile_nullAvatarHue_computesFromEmail() {
        User user = buildUser();
        user.setAvatarHue(null);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));

        UserProfileResponse response = userService.getMyProfile();

        assertThat(response.getAvatarHue()).isGreaterThanOrEqualTo(0).isLessThan(360);
    }

    @Test
    void getMyProfile_setAvatarHue_usesPersistedValue() {
        User user = buildUser();
        user.setAvatarHue(180);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));

        UserProfileResponse response = userService.getMyProfile();

        assertThat(response.getAvatarHue()).isEqualTo(180);
    }

    @Test
    void getMyProfile_withSignerInfo_returnsOwnSignerInfo() {
        User user = buildUser();
        user.setSignerInfo(SignerInfo.builder()
                .name("Signer Name").idType(SignerIdType.PASSPORT).idNumber("B1234567")
                .phone("0987654321").email("signer@example.com").address("Ha Noi").build());
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));

        UserProfileResponse response = userService.getMyProfile();

        assertThat(response.getSignerInfo().getName()).isEqualTo("Signer Name");
        assertThat(response.getSignerInfo().getIdNumber()).isEqualTo("B1234567");
        assertThat(response.getSignerInfo().getIdTitle()).isEqualTo("Passport number");
        assertThat(response.getSignerInfo().getEmail()).isEqualTo("signer@example.com");
        // account values stay independent of the signer values
        assertThat(response.getEmail()).isEqualTo(EMAIL);
        assertThat(response.getFullName()).isEqualTo("Test User");
        assertThat(response.getPhone()).isEqualTo("0912345678");
        // only the caller's own account is looked up
        verify(userRepository).findByEmail(EMAIL);
        verifyNoMoreInteractions(userRepository);
    }

    @Test
    void getMyProfile_withoutSignerInfo_returnsNullSignerInfo() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(buildUser()));

        assertThat(userService.getMyProfile().getSignerInfo()).isNull();
    }

    // -------------------------------------------------------------------------
    // updateProfile
    // -------------------------------------------------------------------------

    @Test
    void updateProfile_allFields_updatesAndReturns() {
        User user = buildUser();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);

        UpdateProfileRequest req = new UpdateProfileRequest();
        req.setFullName("New Name");
        req.setPhone("0999999999");
        req.setCompanyName("New Corp");
        req.setDisplayTitle("CEO");

        UserProfileResponse response = userService.updateProfile(req);

        assertThat(user.getFullName()).isEqualTo("New Name");
        assertThat(user.getPhone()).isEqualTo("0999999999");
        assertThat(user.getCompanyName()).isEqualTo("New Corp");
        assertThat(user.getDisplayTitle()).isEqualTo("CEO");
        verify(userRepository).save(user);
    }

    @Test
    void updateProfile_partialFields_onlyUpdatesNonNull() {
        User user = buildUser();
        user.setPhone("0111111111");
        user.setCompanyName("Original Corp");
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);

        UpdateProfileRequest req = new UpdateProfileRequest();
        req.setFullName("Updated Name");
        // phone and companyName are null — should not be changed

        userService.updateProfile(req);

        assertThat(user.getPhone()).isEqualTo("0111111111");
        assertThat(user.getCompanyName()).isEqualTo("Original Corp");
    }

    @Test
    void updateProfile_userNotFound_throwsUserNotFound() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.updateProfile(new UpdateProfileRequest()))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.USER_NOT_FOUND);
    }

    // -------------------------------------------------------------------------
    // getNotificationPreferences
    // -------------------------------------------------------------------------

    @Test
    void getNotificationPreferences_exists_returnsResponse() {
        User user = buildUser();
        NotificationPreference pref = buildPreference(user);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationPreferenceRepository.findByUser(user)).thenReturn(Optional.of(pref));

        NotificationPreferenceResponse response = userService.getNotificationPreferences();

        assertThat(response.isStageChanges()).isTrue();
        assertThat(response.isPaymentReceipts()).isTrue();
        assertThat(response.isTeamMessages()).isTrue();
        assertThat(response.isProductUpdates()).isFalse();
    }

    @Test
    void getNotificationPreferences_noRow_teamMessagesEmailDefaultsOn() {
        User user = buildUser();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationPreferenceRepository.findByUser(user)).thenReturn(Optional.empty());

        assertThat(userService.getNotificationPreferences().isTeamMessagesEmail()).isTrue();
    }

    @Test
    void getNotificationPreferences_storedOff_returnsOff() {
        User user = buildUser();
        NotificationPreference pref = buildPreference(user);
        pref.setTeamMessagesEmail(false);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationPreferenceRepository.findByUser(user)).thenReturn(Optional.of(pref));

        assertThat(userService.getNotificationPreferences().isTeamMessagesEmail()).isFalse();
    }

    @Test
    void getNotificationPreferences_noRow_returnsDefaultsWithoutSaving() {
        User user = buildUser();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationPreferenceRepository.findByUser(user)).thenReturn(Optional.empty());

        NotificationPreferenceResponse response = userService.getNotificationPreferences();

        NotificationPreference defaults = NotificationPreference.builder().build();
        assertThat(response.getEmailLanguage()).isEqualTo("vi");
        assertThat(response).usingRecursiveComparison().ignoringFields("emailLanguage").isEqualTo(defaults);
        verify(notificationPreferenceRepository, never()).save(any());
    }

    @Test
    void getNotificationPreferences_storedEnglish_returnsEn() {
        User user = buildUser();
        NotificationPreference pref = buildPreference(user);
        pref.setEmailLanguage(EmailLanguage.EN);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationPreferenceRepository.findByUser(user)).thenReturn(Optional.of(pref));

        assertThat(userService.getNotificationPreferences().getEmailLanguage()).isEqualTo("en");
    }

    // -------------------------------------------------------------------------
    // updateNotificationPreferences
    // -------------------------------------------------------------------------

    @Test
    void updateNotificationPreferences_updatesAllFields() {
        User user = buildUser();
        NotificationPreference pref = buildPreference(user);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationPreferenceRepository.findByUser(user)).thenReturn(Optional.of(pref));
        when(notificationPreferenceRepository.save(pref)).thenReturn(pref);

        NotificationPreferenceRequest req = new NotificationPreferenceRequest();
        req.setStageChanges(false);
        req.setStageChangesEmail(false);
        req.setPaymentReceipts(false);
        req.setPaymentReceiptsEmail(false);
        req.setTeamMessages(false);
        req.setProductUpdates(true);
        req.setProductUpdatesEmail(true);

        NotificationPreferenceResponse response = userService.updateNotificationPreferences(req);

        assertThat(pref.isStageChanges()).isFalse();
        assertThat(pref.isProductUpdates()).isTrue();
        verify(notificationPreferenceRepository).save(pref);
    }

    @Test
    void updateNotificationPreferences_noRow_createsRowForCallerWithDefaultLanguage() {
        User user = buildUser();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationPreferenceRepository.findByUser(user)).thenReturn(Optional.empty());
        when(notificationPreferenceRepository.save(any(NotificationPreference.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        NotificationPreferenceRequest req = new NotificationPreferenceRequest();
        req.setProductUpdates(true);

        NotificationPreferenceResponse response = userService.updateNotificationPreferences(req);

        ArgumentCaptor<NotificationPreference> captor = ArgumentCaptor.forClass(NotificationPreference.class);
        verify(notificationPreferenceRepository).save(captor.capture());
        assertThat(captor.getValue().getUser()).isSameAs(user);
        assertThat(captor.getValue().getEmailLanguage()).isEqualTo(EmailLanguage.VI);
        assertThat(captor.getValue().isProductUpdates()).isTrue();
        // booleans are a full overwrite: omitted = false, even where the default is true
        assertThat(captor.getValue().isStageChanges()).isFalse();
        assertThat(response.getEmailLanguage()).isEqualTo("vi");
    }

    @ParameterizedTest
    @CsvSource({"vi,EN,VI", "en,VI,EN"})
    void updateNotificationPreferences_language_isSaved(String code, EmailLanguage stored, EmailLanguage expected) {
        NotificationPreference pref = stubExistingPreference(stored);
        NotificationPreferenceRequest req = new NotificationPreferenceRequest();
        req.setEmailLanguage(code);

        NotificationPreferenceResponse response = userService.updateNotificationPreferences(req);

        assertThat(pref.getEmailLanguage()).isEqualTo(expected);
        assertThat(response.getEmailLanguage()).isEqualTo(code);
        verify(notificationPreferenceRepository).save(pref);
    }

    @Test
    void updateNotificationPreferences_languageOmitted_keepsStoredValue() {
        NotificationPreference pref = stubExistingPreference(EmailLanguage.EN);

        NotificationPreferenceResponse response =
                userService.updateNotificationPreferences(new NotificationPreferenceRequest());

        assertThat(pref.getEmailLanguage()).isEqualTo(EmailLanguage.EN);
        assertThat(response.getEmailLanguage()).isEqualTo("en");
    }

    @Test
    void updateNotificationPreferences_teamMessagesEmailOffThenOn_isPersistedAndReturned() {
        NotificationPreference pref = stubExistingPreference(EmailLanguage.VI);
        NotificationPreferenceRequest off = new NotificationPreferenceRequest();
        off.setTeamMessagesEmail(false);

        NotificationPreferenceResponse offResponse = userService.updateNotificationPreferences(off);

        assertThat(pref.isTeamMessagesEmail()).isFalse();
        assertThat(offResponse.isTeamMessagesEmail()).isFalse();

        NotificationPreferenceRequest on = new NotificationPreferenceRequest();
        on.setTeamMessagesEmail(true);

        NotificationPreferenceResponse onResponse = userService.updateNotificationPreferences(on);

        assertThat(pref.isTeamMessagesEmail()).isTrue();
        assertThat(onResponse.isTeamMessagesEmail()).isTrue();
    }

    @Test
    void updateNotificationPreferences_teamMessagesEmailOmitted_keepsStoredValueAndOtherSwitchesOverwrite() {
        NotificationPreference pref = stubExistingPreference(EmailLanguage.VI);
        pref.setTeamMessagesEmail(false);
        NotificationPreferenceRequest req = new NotificationPreferenceRequest();
        req.setTeamMessages(true);
        req.setStageChanges(true);

        NotificationPreferenceResponse response = userService.updateNotificationPreferences(req);

        assertThat(pref.isTeamMessagesEmail()).isFalse();
        assertThat(response.isTeamMessagesEmail()).isFalse();
        assertThat(response.isTeamMessages()).isTrue();
        assertThat(response.isStageChanges()).isTrue();
        assertThat(response.isStageChangesEmail()).isFalse();
    }

    @Test
    void updateNotificationPreferences_teamMessagesEmailOmittedKeepsOnWhenStoredOn() {
        NotificationPreference pref = stubExistingPreference(EmailLanguage.VI);

        userService.updateNotificationPreferences(new NotificationPreferenceRequest());

        assertThat(pref.isTeamMessagesEmail()).isTrue();
    }

    @Test
    void updateNotificationPreferences_noRowAndFieldOmitted_newRowHasTeamMessagesEmailOn() {
        User user = buildUser();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationPreferenceRepository.findByUser(user)).thenReturn(Optional.empty());
        when(notificationPreferenceRepository.save(any(NotificationPreference.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        NotificationPreferenceResponse response =
                userService.updateNotificationPreferences(new NotificationPreferenceRequest());

        assertThat(response.isTeamMessagesEmail()).isTrue();
    }

    @Test
    void updateNotificationPreferences_noRowAndFieldOff_newRowStoresOff() {
        User user = buildUser();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationPreferenceRepository.findByUser(user)).thenReturn(Optional.empty());
        when(notificationPreferenceRepository.save(any(NotificationPreference.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        NotificationPreferenceRequest req = new NotificationPreferenceRequest();
        req.setTeamMessagesEmail(false);

        assertThat(userService.updateNotificationPreferences(req).isTeamMessagesEmail()).isFalse();
    }

    @Test
    void updateNotificationPreferences_unknownLanguage_throwsValidationErrorAndSavesNothing() {
        User user = buildUser();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationPreferenceRepository.findByUser(user)).thenReturn(Optional.of(buildPreference(user)));
        NotificationPreferenceRequest req = new NotificationPreferenceRequest();
        req.setEmailLanguage("fr");

        assertThatThrownBy(() -> userService.updateNotificationPreferences(req))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
        verify(notificationPreferenceRepository, never()).save(any());
    }

    // -------------------------------------------------------------------------
    // updatePrivacyPolicyConsent (US-9: accepted is a nullable Boolean)
    // -------------------------------------------------------------------------

    @Test
    void updatePrivacyPolicyConsent_true_setsAcceptedAndTimestamp() {
        User user = buildUser();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        com.orivo.OS.dto.request.PrivacyPolicyConsentRequest request = new com.orivo.OS.dto.request.PrivacyPolicyConsentRequest();
        request.setAccepted(true);

        LocalDateTime before = JvmZone.utcNow();
        try (JvmZone zone = JvmZone.vietnam()) {
            userService.updatePrivacyPolicyConsent(request);
        }

        assertThat(user.isPrivacyPolicyAccepted()).isTrue();
        assertThat(user.getPrivacyPolicyAcceptedAt()).isBetween(before, JvmZone.utcNow());
        verify(userRepository).save(user);
    }

    @Test
    void updatePrivacyPolicyConsent_falseOrNull_withdrawsConsentAndClearsTimestamp() {
        for (Boolean value : new Boolean[]{Boolean.FALSE, null}) {
            User user = buildUser();
            user.setPrivacyPolicyAccepted(true);
            user.setPrivacyPolicyAcceptedAt(java.time.LocalDateTime.now());
            when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
            when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
            com.orivo.OS.dto.request.PrivacyPolicyConsentRequest request = new com.orivo.OS.dto.request.PrivacyPolicyConsentRequest();
            request.setAccepted(value);

            userService.updatePrivacyPolicyConsent(request);

            assertThat(user.isPrivacyPolicyAccepted()).isFalse();
            assertThat(user.getPrivacyPolicyAcceptedAt()).isNull();
        }
    }

    // -------------------------------------------------------------------------
    // BUG-045: getMyProfile reuses the authenticated User principal
    // -------------------------------------------------------------------------

    private void authenticateWithUserPrincipal(User principal) {
        var auth = new UsernamePasswordAuthenticationToken(principal, null, Collections.emptyList());
        var ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(auth);
        SecurityContextHolder.setContext(ctx);
    }

    @Test
    void getMyProfile_userPrincipal_doesNotQueryRepository() {
        User principal = buildUser();
        authenticateWithUserPrincipal(principal);

        UserProfileResponse response = userService.getMyProfile();

        assertThat(response.getId()).isEqualTo(principal.getId());
        assertThat(response.getEmail()).isEqualTo(EMAIL);
        verifyNoInteractions(userRepository);
    }

    @Test
    void getMyProfile_userPrincipal_returnsSameResponseAsLookupPath() {
        User user = buildUser();
        user.setSignerInfo(SignerInfo.builder()
                .name("Signer Name").idType(SignerIdType.PASSPORT).idNumber("B1234567")
                .build());

        // Fallback path: string principal -> by-email lookup.
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        UserProfileResponse viaLookup = userService.getMyProfile();

        // Principal path: same entity as principal.
        authenticateWithUserPrincipal(user);
        UserProfileResponse viaPrincipal = userService.getMyProfile();

        assertThat(viaPrincipal).usingRecursiveComparison().isEqualTo(viaLookup);
        verify(userRepository, times(1)).findByEmail(EMAIL);
    }

    @Test
    void getMyProfile_nonUserPrincipal_looksUpExactlyOnce() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(buildUser()));

        UserProfileResponse response = userService.getMyProfile();

        assertThat(response.getEmail()).isEqualTo(EMAIL);
        verify(userRepository, times(1)).findByEmail(EMAIL);
        verifyNoMoreInteractions(userRepository);
    }

    @Test
    void updateProfile_userPrincipal_stillLoadsFreshUser() {
        User principal = buildUser();
        principal.setFullName("Stale Name");
        authenticateWithUserPrincipal(principal);

        User fresh = buildUser();
        fresh.setId(principal.getId());
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(fresh));
        when(userRepository.save(fresh)).thenReturn(fresh);

        UpdateProfileRequest req = new UpdateProfileRequest();
        req.setPhone("0999999999");

        UserProfileResponse response = userService.updateProfile(req);

        verify(userRepository, times(1)).findByEmail(EMAIL);
        verify(userRepository).save(fresh);
        assertThat(fresh.getPhone()).isEqualTo("0999999999");
        assertThat(principal.getPhone()).isEqualTo("0912345678");
        assertThat(response.getFullName()).isEqualTo("Test User");
    }

    // -------------------------------------------------------------------------
    // uploadAvatar (US-12-BE-2)
    // -------------------------------------------------------------------------

    private static final byte[] PNG_BYTES = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0};
    private static final byte[] JPEG_BYTES = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0, 0};

    @Test
    void uploadAvatar_jpeg_storedAsJpgAndOldPngDeleted() throws IOException {
        User user = buildUser();
        user.setAvatarKey("users/avts/" + user.getId() + ".png");
        String oldKey = user.getAvatarKey();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);
        MockMultipartFile file = new MockMultipartFile("file", "me.png", "image/jpeg", JPEG_BYTES);
        String newKey = "users/avts/" + user.getId() + ".jpg";

        userService.uploadAvatar(file);

        verify(storageService).uploadWithKey(file, newKey, "image/jpeg");
        verify(storageService).delete(oldKey);
        assertThat(user.getAvatarKey()).isEqualTo(newKey);
    }

    @Test
    void uploadAvatar_jpgDeclaredAsImageJpg_alias_accepted() throws IOException {
        User user = buildUser();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);
        MockMultipartFile file = new MockMultipartFile("file", "me.jpg", "image/jpg", JPEG_BYTES);

        userService.uploadAvatar(file);

        verify(storageService).uploadWithKey(file, "users/avts/" + user.getId() + ".jpg", "image/jpeg");
        verify(storageService, never()).delete(any());
    }

    @Test
    void uploadAvatar_pngDeclaredAsJpeg_rejectedNothingChanged() throws IOException {
        MockMultipartFile file = new MockMultipartFile("file", "me.jpg", "image/jpeg", PNG_BYTES);

        assertThatThrownBy(() -> userService.uploadAvatar(file))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_AVATAR_FILE_TYPE);

        verify(storageService, never()).uploadWithKey(any(), any(), any());
        verify(storageService, never()).delete(any());
        verify(userRepository, never()).save(any());
    }

    @Test
    void uploadAvatar_textRenamedPng_rejected() throws IOException {
        MockMultipartFile file = new MockMultipartFile("file", "me.png", "image/png", "hello world".getBytes());

        assertThatThrownBy(() -> userService.uploadAvatar(file))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_AVATAR_FILE_TYPE);

        verify(storageService, never()).uploadWithKey(any(), any(), any());
        verify(userRepository, never()).save(any());
    }

    @Test
    void uploadAvatar_pdfBytes_rejected() throws IOException {
        byte[] pdf = "%PDF-1.7 content".getBytes();
        MockMultipartFile file = new MockMultipartFile("file", "me.pdf", "application/pdf", pdf);

        assertThatThrownBy(() -> userService.uploadAvatar(file))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_AVATAR_FILE_TYPE);
        verify(storageService, never()).uploadWithKey(any(), any(), any());
    }

    @Test
    void uploadAvatar_emptyFile_noFilesProvided() {
        MockMultipartFile file = new MockMultipartFile("file", "me.png", "image/png", new byte[0]);

        assertThatThrownBy(() -> userService.uploadAvatar(file))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.NO_FILES_PROVIDED);
    }

    @Test
    void uploadAvatar_sameExtension_noDelete() throws IOException {
        User user = buildUser();
        String key = "users/avts/" + user.getId() + ".png";
        user.setAvatarKey(key);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);
        MockMultipartFile file = new MockMultipartFile("file", "me.png", "image/png", PNG_BYTES);

        userService.uploadAvatar(file);

        verify(storageService).uploadWithKey(file, key, "image/png");
        verify(storageService, never()).delete(any());
    }

    @Test
    void uploadAvatar_noPreviousAvatar_noDelete() throws IOException {
        User user = buildUser();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);
        MockMultipartFile file = new MockMultipartFile("file", "me.png", "image/png", PNG_BYTES);

        userService.uploadAvatar(file);

        verify(storageService, never()).delete(any());
        assertThat(user.getAvatarKey()).isEqualTo("users/avts/" + user.getId() + ".png");
    }

    @Test
    void uploadAvatar_deleteOfOldObjectFails_uploadStillSucceeds() throws IOException {
        User user = buildUser();
        String oldKey = "users/avts/" + user.getId() + ".png";
        user.setAvatarKey(oldKey);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);
        doThrow(new RuntimeException("storage down")).when(storageService).delete(oldKey);
        MockMultipartFile file = new MockMultipartFile("file", "me.jpg", "image/jpeg", JPEG_BYTES);

        UserProfileResponse response = userService.uploadAvatar(file);

        assertThat(response).isNotNull();
        assertThat(user.getAvatarKey()).isEqualTo("users/avts/" + user.getId() + ".jpg");
        verify(userRepository).save(user);
    }

    @Test
    void uploadAvatar_storageFails_throwsUploadFailedAndKeyUnchanged() throws IOException {
        User user = buildUser();
        String oldKey = "users/avts/" + user.getId() + ".png";
        user.setAvatarKey(oldKey);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        MockMultipartFile file = new MockMultipartFile("file", "me.jpg", "image/jpeg", JPEG_BYTES);
        doThrow(new IOException("boom")).when(storageService).uploadWithKey(any(), any(), any());

        assertThatThrownBy(() -> userService.uploadAvatar(file))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.FILE_UPLOAD_FAILED);

        assertThat(user.getAvatarKey()).isEqualTo(oldKey);
        verify(storageService, never()).delete(any());
        verify(userRepository, never()).save(any());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private User buildUser() {
        return User.builder()
                .id(java.util.UUID.randomUUID())
                .email(EMAIL)
                .password("encoded")
                .fullName("Test User")
                .phone("0912345678")
                .companyName("Test Corp")
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .avatarHue(120)
                .build();
    }

    private NotificationPreference stubExistingPreference(EmailLanguage stored) {
        User user = buildUser();
        NotificationPreference pref = buildPreference(user);
        pref.setEmailLanguage(stored);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationPreferenceRepository.findByUser(user)).thenReturn(Optional.of(pref));
        when(notificationPreferenceRepository.save(pref)).thenReturn(pref);
        return pref;
    }

    private NotificationPreference buildPreference(User user) {
        return NotificationPreference.builder()
                .id(java.util.UUID.randomUUID())
                .user(user)
                .stageChanges(true)
                .stageChangesEmail(true)
                .paymentReceipts(true)
                .paymentReceiptsEmail(true)
                .teamMessages(true)
                .productUpdates(false)
                .productUpdatesEmail(false)
                .build();
    }

    // -------------------------------------------------------------------------
    // country (US-126)
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "VIETNAM, GLOBAL,  GLOBAL",
            "GLOBAL,  VIETNAM, VIETNAM",
            "GLOBAL,  NULL,    GLOBAL"})
    void updateProfile_country_changesOnlyWhenSent(CustomerCountry stored, String sent, CustomerCountry expected) {
        User user = buildUser();
        user.setCountry(stored);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);
        UpdateProfileRequest req = new UpdateProfileRequest();
        req.setCountry(sent);

        UserProfileResponse response = userService.updateProfile(req);

        assertThat(response.getCountry()).isEqualTo(expected);
        verifyNoInteractions(notificationPreferenceRepository);
    }

    @Test
    void updateProfile_unknownCountry_savesNothing() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(buildUser()));
        UpdateProfileRequest req = new UpdateProfileRequest();
        req.setCountry("US");

        assertThatThrownBy(() -> userService.updateProfile(req))
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
        verify(userRepository, never()).save(any());
    }

    /** Same language as a registration with that country, unless the user has chosen a language. */
    @ParameterizedTest
    @CsvSource({
            "GLOBAL,  true,  VI, EN",
            "VIETNAM, true,  VI, VI",
            "GLOBAL,  false, VI, VI",
            "VIETNAM, false, EN, EN"})
    void updateProfile_unconfirmedCountry_confirmsAndSetsDefaultLanguage(
            String sent, boolean languageFromCountry, EmailLanguage stored, EmailLanguage expected) {
        User user = buildUser();
        user.setCountryConfirmed(false);
        NotificationPreference pref = buildPreference(user);
        pref.setEmailLanguage(stored);
        pref.setEmailLanguageFromCountry(languageFromCountry);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);
        when(notificationPreferenceRepository.findByUser(user)).thenReturn(Optional.of(pref));
        UpdateProfileRequest req = new UpdateProfileRequest();
        req.setCountry(sent);

        UserProfileResponse response = userService.updateProfile(req);

        assertThat(response.isCountryConfirmed()).isTrue();
        assertThat(response.getCountry()).isEqualTo(CustomerCountry.valueOf(sent));
        assertThat(pref.getEmailLanguage()).isEqualTo(expected);
        assertThat(pref.isEmailLanguageFromCountry()).isFalse();
    }

    @Test
    void updateProfile_withoutCountry_staysUnconfirmed() {
        User user = buildUser();
        user.setCountryConfirmed(false);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);
        UpdateProfileRequest req = new UpdateProfileRequest();
        req.setFullName("New Name");

        assertThat(userService.updateProfile(req).isCountryConfirmed()).isFalse();
        verifyNoInteractions(notificationPreferenceRepository);
    }

    @Test
    void updateNotificationPreferences_language_isNoLongerProvisional() {
        NotificationPreference pref = stubExistingPreference(EmailLanguage.VI);
        pref.setEmailLanguageFromCountry(true);
        NotificationPreferenceRequest req = new NotificationPreferenceRequest();
        req.setEmailLanguage("vi");

        userService.updateNotificationPreferences(req);

        assertThat(pref.isEmailLanguageFromCountry()).isFalse();
    }
}
