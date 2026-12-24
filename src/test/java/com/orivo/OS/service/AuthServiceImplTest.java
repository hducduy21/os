package com.orivo.OS.service;

import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.ParameterizedTest;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.config.JwtService;
import com.orivo.OS.dto.request.LoginRequest;
import com.orivo.OS.dto.request.RefreshTokenRequest;
import com.orivo.OS.dto.request.RegisterRequest;
import com.orivo.OS.dto.response.AuthResponse;
import com.orivo.OS.entity.NotificationPreference;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.RateLimitedException;
import com.orivo.OS.repository.NotificationPreferenceRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.ChatService;
import com.orivo.OS.service.LoginAttemptService;
import com.orivo.OS.service.impl.AuthServiceImpl;
import com.orivo.OS.support.JvmZone;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link AuthServiceImpl}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private NotificationPreferenceRepository notificationPreferenceRepository;
    @Mock
    private ChatService chatService;

    @Mock
    private LoginAttemptService loginAttemptService;

    @Spy
    private UserStatusPolicy userStatusPolicy = new UserStatusPolicy();

    @InjectMocks
    private AuthServiceImpl authService;

    // -------------------------------------------------------------------------
    // loadUserByUsername
    // -------------------------------------------------------------------------

    @Test
    void loadUserByUsername_existingEmail_returnsUserDetails() {
        User user = buildUser(UUID.randomUUID(), "alice@example.com", UserStatus.ACTIVE);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));

        var result = authService.loadUserByUsername("alice@example.com");

        assertThat(result.getUsername()).isEqualTo("alice@example.com");
    }

    @Test
    void loadUserByUsername_unknownEmail_throwsUsernameNotFoundException() {
        when(userRepository.findByEmail("unknown@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.loadUserByUsername("unknown@example.com"))
                .isInstanceOf(UsernameNotFoundException.class);
    }

    // -------------------------------------------------------------------------
    // login
    // -------------------------------------------------------------------------

    @Test
    void login_validCredentials_returnsAuthResponse() {
        User user = buildUser(UUID.randomUUID(), "alice@example.com", UserStatus.ACTIVE);
        LoginRequest req = loginRequest("alice@example.com", "password");

        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("password", "encoded")).thenReturn(true);
        when(jwtService.generateAccessToken(user)).thenReturn("access-token");
        when(refreshTokenService.issue(user)).thenReturn("refresh-jwt");

        AuthResponse response = authService.login(req, "127.0.0.1");

        assertThat(response.getToken()).isEqualTo("access-token");
        assertThat(response.getRefreshToken()).isEqualTo("refresh-jwt");
        assertThat(response.getEmail()).isEqualTo("alice@example.com");
        assertThat(response.getRole()).isEqualTo("CUSTOMER");
        assertThat(response.getTokenType()).isEqualTo("Bearer");
    }

    @Test
    void login_unknownEmail_throwsInvalidCredentials() {
        when(userRepository.findByEmail(anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(loginRequest("x@x.com", "pw"), "127.0.0.1"))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_CREDENTIALS);
    }

    @Test
    void login_wrongPassword_throwsInvalidCredentials() {
        User user = buildUser(UUID.randomUUID(), "alice@example.com", UserStatus.ACTIVE);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", "encoded")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(loginRequest("alice@example.com", "wrong"), "127.0.0.1"))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_CREDENTIALS);
    }

    @Test
    void login_bannedAccount_throwsAccountBanned() {
        User user = buildUser(UUID.randomUUID(), "alice@example.com", UserStatus.BANNED);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("pw", "encoded")).thenReturn(true);

        assertThatThrownBy(() -> authService.login(loginRequest("alice@example.com", "pw"), "127.0.0.1"))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_BANNED);
        verify(userStatusPolicy).check(user);
        verify(jwtService, never()).generateAccessToken(any());
    }

    @Test
    void login_inactiveAccount_throwsAccountDisabled() {
        User user = buildUser(UUID.randomUUID(), "alice@example.com", UserStatus.INACTIVE);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("pw", "encoded")).thenReturn(true);

        assertThatThrownBy(() -> authService.login(loginRequest("alice@example.com", "pw"), "127.0.0.1"))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_DISABLED);
    }

    // -------------------------------------------------------------------------
    // register
    // -------------------------------------------------------------------------

    @Test
    void register_newEmail_createsUserAndReturnsAuthResponse() {
        RegisterRequest req = registerRequest("bob@example.com", "pw");
        User savedUser = buildUser(UUID.randomUUID(), "bob@example.com", UserStatus.ACTIVE);

        when(userRepository.existsByEmail("bob@example.com")).thenReturn(false);
        when(passwordEncoder.encode("pw")).thenReturn("hashed");
        when(userRepository.saveAndFlush(any(User.class))).thenReturn(savedUser);
        when(notificationPreferenceRepository.save(any(NotificationPreference.class)))
                .thenReturn(NotificationPreference.builder().user(savedUser).build());
        when(jwtService.generateAccessToken(savedUser)).thenReturn("access-token");
        when(refreshTokenService.issue(savedUser)).thenReturn("refresh-jwt");

        AuthResponse response = authService.register(req);

        assertThat(response.getEmail()).isEqualTo("bob@example.com");
        assertThat(response.getRole()).isEqualTo("CUSTOMER");
        verify(notificationPreferenceRepository).save(any(NotificationPreference.class));
    }

    @Test
    void register_privacyPolicyAccepted_storesConsentTimeAsUtc() {
        RegisterRequest req = registerRequest("bob@example.com", "pw");
        req.setPrivacyPolicyAccepted(true);
        User savedUser = buildUser(UUID.randomUUID(), "bob@example.com", UserStatus.ACTIVE);
        when(passwordEncoder.encode("pw")).thenReturn("hashed");
        when(userRepository.saveAndFlush(any(User.class))).thenReturn(savedUser);

        LocalDateTime before = JvmZone.utcNow();
        try (JvmZone zone = JvmZone.vietnam()) {
            authService.register(req);
        }

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getPrivacyPolicyAcceptedAt()).isBetween(before, JvmZone.utcNow());
    }

    @Test
    void register_consentFalse_throwsPrivacyPolicyNotAcceptedAndCreatesNothing() {
        RegisterRequest req = registerRequest("bob@example.com", "pw");
        req.setPrivacyPolicyAccepted(false);

        assertThatThrownBy(() -> authService.register(req))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PRIVACY_POLICY_NOT_ACCEPTED);

        verifyNoInteractions(userRepository, notificationPreferenceRepository, chatService, jwtService, refreshTokenService);
    }

    @Test
    void register_consentAbsent_defaultsToFalseAndIsRejected() {
        RegisterRequest req = new RegisterRequest();
        req.setEmail("bob@example.com");
        req.setPassword("pw");
        req.setFullName("Test User");

        assertThatThrownBy(() -> authService.register(req))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PRIVACY_POLICY_NOT_ACCEPTED);

        verifyNoInteractions(userRepository, notificationPreferenceRepository, chatService, jwtService, refreshTokenService);
    }

    @Test
    void register_consentFalseWithExistingEmail_reportsConsentErrorFirst() {
        RegisterRequest req = registerRequest("existing@example.com", "pw");
        req.setPrivacyPolicyAccepted(false);

        assertThatThrownBy(() -> authService.register(req))
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PRIVACY_POLICY_NOT_ACCEPTED);

        verify(userRepository, never()).existsByEmail(anyString());
    }

    @Test
    void register_consentTrue_storesConsentFlagAndTime() {
        RegisterRequest req = registerRequest("bob@example.com", "pw");
        req.setPrivacyPolicyAccepted(true);
        User savedUser = buildUser(UUID.randomUUID(), "bob@example.com", UserStatus.ACTIVE);
        when(passwordEncoder.encode("pw")).thenReturn("hashed");
        when(userRepository.saveAndFlush(any(User.class))).thenReturn(savedUser);

        LocalDateTime before = JvmZone.utcNow();
        authService.register(req);

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().isPrivacyPolicyAccepted()).isTrue();
        assertThat(saved.getValue().getPrivacyPolicyAcceptedAt()).isBetween(before, JvmZone.utcNow());
    }

    @Test
    void register_existingEmail_throwsEmailAlreadyExists() {
        when(userRepository.existsByEmail("existing@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(registerRequest("existing@example.com", "pw")))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.EMAIL_ALREADY_EXISTS);

        verify(userRepository, never()).save(any());
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void register_newUser_hasCustomerRole() {
        RegisterRequest req = registerRequest("new@example.com", "pw");
        when(userRepository.existsByEmail("new@example.com")).thenReturn(false);
        when(passwordEncoder.encode("pw")).thenReturn("hashed");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            assertThat(u.getRole()).isEqualTo(Role.CUSTOMER);
            assertThat(u.getStatus()).isEqualTo(UserStatus.ACTIVE);
            return buildUser(UUID.randomUUID(), "new@example.com", UserStatus.ACTIVE);
        });
        when(notificationPreferenceRepository.save(any())).thenReturn(null);
        when(jwtService.generateAccessToken(any(User.class))).thenReturn("token");
        when(refreshTokenService.issue(any(User.class))).thenReturn("refresh-jwt");

        authService.register(req);
    }

    // -------------------------------------------------------------------------
    // refreshToken
    // -------------------------------------------------------------------------

    @Test
    void refreshToken_validToken_returnsNewAuthResponse() {
        User user = buildUser(UUID.randomUUID(), "alice@example.com", UserStatus.ACTIVE);
        RefreshTokenRequest req = new RefreshTokenRequest();
        req.setRefreshToken("old-refresh-jwt");

        when(refreshTokenService.refresh("old-refresh-jwt"))
                .thenReturn(new RefreshTokenService.RefreshedSession(user, "new-access-token", "new-refresh-jwt"));

        AuthResponse response = authService.refreshToken(req);

        assertThat(response.getToken()).isEqualTo("new-access-token");
        assertThat(response.getRefreshToken()).isEqualTo("new-refresh-jwt");
        assertThat(response.getEmail()).isEqualTo("alice@example.com");
        verifyNoInteractions(jwtService);
    }

    @Test
    void refreshToken_invalidToken_throwsFromService() {
        RefreshTokenRequest req = new RefreshTokenRequest();
        req.setRefreshToken("bad-token");
        when(refreshTokenService.refresh("bad-token"))
                .thenThrow(new AppException(ErrorCode.REFRESH_TOKEN_NOT_FOUND));

        assertThatThrownBy(() -> authService.refreshToken(req))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.REFRESH_TOKEN_NOT_FOUND);
    }

    // -------------------------------------------------------------------------
    // logout
    // -------------------------------------------------------------------------

    @Test
    void logout_anyToken_completesWithoutInspectingIt() {
        for (String token : new String[]{"valid-jwt", "expired-jwt", "garbage", "", null}) {
            RefreshTokenRequest req = new RefreshTokenRequest();
            req.setRefreshToken(token);

            assertThatCode(() -> authService.logout(req)).doesNotThrowAnyException();
        }

        verifyNoInteractions(refreshTokenService, jwtService, userRepository);
    }

    // ---- login throttle (US-7, BUG-050: tryAcquire / onSuccess / release) ----

    @Test
    void login_throttleLocked_throwsRateLimitedBeforeAnyLookupOrPasswordCheck() {
        when(loginAttemptService.tryAcquire("alice@example.com", "1.2.3.4"))
                .thenThrow(new RateLimitedException(ErrorCode.TOO_MANY_LOGIN_ATTEMPTS, 120));

        assertThatThrownBy(() -> authService.login(loginRequest("alice@example.com", "pw"), "1.2.3.4"))
                .isInstanceOfSatisfying(RateLimitedException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_LOGIN_ATTEMPTS);
                    assertThat(e.getRetryAfterSeconds()).isEqualTo(120);
                });

        verifyNoInteractions(userRepository, passwordEncoder, jwtService, refreshTokenService);
        verify(loginAttemptService, never()).release(any());
        verify(loginAttemptService, never()).onSuccess(any());
    }

    @Test
    void login_unknownEmail_comparesDummyHashAndKeepsSlotCounted() {
        LoginAttemptService.Attempt attempt = stubAcquire("ghost@example.com", "1.2.3.4");
        when(userRepository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(loginRequest("ghost@example.com", "pw"), "1.2.3.4"))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS));

        var order = inOrder(loginAttemptService, userRepository, passwordEncoder);
        order.verify(loginAttemptService).tryAcquire("ghost@example.com", "1.2.3.4");
        order.verify(userRepository).findByEmail("ghost@example.com");
        order.verify(passwordEncoder).matches("pw", dummyHash());
        verify(loginAttemptService, never()).release(attempt);
        verify(loginAttemptService, never()).onSuccess(any());
    }

    @Test
    void login_wrongPassword_keepsSlotCounted() {
        LoginAttemptService.Attempt attempt = stubAcquire("alice@example.com", "1.2.3.4");
        User user = buildUser(UUID.randomUUID(), "alice@example.com", UserStatus.ACTIVE);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", "encoded")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(loginRequest("alice@example.com", "wrong"), "1.2.3.4"))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS));

        verify(loginAttemptService).tryAcquire("alice@example.com", "1.2.3.4");
        verify(loginAttemptService, never()).release(attempt);
        verify(loginAttemptService, never()).onSuccess(any());
        verify(loginAttemptService, never()).reset(any());
    }

    @Test
    void login_correctPasswordBanned_returns403AndReleasesSlot() {
        LoginAttemptService.Attempt attempt = stubAcquire("alice@example.com", "1.2.3.4");
        User user = buildUser(UUID.randomUUID(), "alice@example.com", UserStatus.BANNED);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("pw", "encoded")).thenReturn(true);

        assertThatThrownBy(() -> authService.login(loginRequest("alice@example.com", "pw"), "1.2.3.4"))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ACCOUNT_BANNED));

        verify(loginAttemptService).release(attempt);
        verify(loginAttemptService, never()).onSuccess(any());
        verify(jwtService, never()).generateAccessToken(any());
    }

    @Test
    void login_correctPasswordInactive_returns403AndReleasesSlot() {
        LoginAttemptService.Attempt attempt = stubAcquire("alice@example.com", "1.2.3.4");
        User user = buildUser(UUID.randomUUID(), "alice@example.com", UserStatus.INACTIVE);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("pw", "encoded")).thenReturn(true);

        assertThatThrownBy(() -> authService.login(loginRequest("alice@example.com", "pw"), "1.2.3.4"))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ACCOUNT_DISABLED));

        verify(loginAttemptService).release(attempt);
        verify(loginAttemptService, never()).onSuccess(any());
    }

    @Test
    void login_repositoryThrows_releasesSlotAndPropagates() {
        LoginAttemptService.Attempt attempt = stubAcquire("alice@example.com", "1.2.3.4");
        RuntimeException boom = new IllegalStateException("db down");
        when(userRepository.findByEmail("alice@example.com")).thenThrow(boom);

        assertThatThrownBy(() -> authService.login(loginRequest("alice@example.com", "pw"), "1.2.3.4"))
                .isSameAs(boom);

        verify(loginAttemptService).release(attempt);
        verify(loginAttemptService, never()).onSuccess(any());
        verifyNoInteractions(jwtService, refreshTokenService);
    }

    @Test
    void login_success_settlesWithOnSuccessOnly() {
        LoginAttemptService.Attempt attempt = stubAcquire("alice@example.com", "1.2.3.4");
        User user = buildUser(UUID.randomUUID(), "alice@example.com", UserStatus.ACTIVE);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("pw", "encoded")).thenReturn(true);
        when(jwtService.generateAccessToken(user)).thenReturn("access");
        when(refreshTokenService.issue(user)).thenReturn("refresh");

        authService.login(loginRequest("alice@example.com", "pw"), "1.2.3.4");

        var order = inOrder(loginAttemptService, userStatusPolicy);
        order.verify(loginAttemptService).tryAcquire("alice@example.com", "1.2.3.4");
        order.verify(userStatusPolicy).check(user);
        order.verify(loginAttemptService).onSuccess(attempt);
        verify(loginAttemptService, never()).release(any());
    }

    @Test
    void login_nullPassword_returns401AndKeepsSlotCounted() {
        LoginAttemptService.Attempt attempt = stubAcquire("alice@example.com", "1.2.3.4");
        User user = buildUser(UUID.randomUUID(), "alice@example.com", UserStatus.ACTIVE);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("", "encoded")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(loginRequest("alice@example.com", null), "1.2.3.4"))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS));

        verify(passwordEncoder, never()).matches(isNull(), any());
        verify(loginAttemptService, never()).release(attempt);
    }

    @Test
    void login_nullPasswordUnknownEmailNullIp_returns401AndKeepsSlotCounted() {
        LoginAttemptService.Attempt attempt = stubAcquire("ghost@example.com", null);
        when(userRepository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(loginRequest("ghost@example.com", null), null))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS));

        verify(passwordEncoder).matches("", dummyHash());
        verify(loginAttemptService).tryAcquire("ghost@example.com", null);
        verify(loginAttemptService, never()).release(attempt);
    }

    // -------------------------------------------------------------------------
    // BCrypt > 72 bytes (US-9)
    // -------------------------------------------------------------------------

    @Test
    void register_passwordRejectedByEncoder_throwsFieldValidationOnPasswordAndSavesNothing() {
        String longPassword = "\u20ac".repeat(40);
        when(userRepository.existsByEmail("bob@example.com")).thenReturn(false);
        when(passwordEncoder.encode(longPassword)).thenThrow(new IllegalArgumentException("password cannot be more than 72 bytes"));

        assertThatThrownBy(() -> authService.register(registerRequest("bob@example.com", longPassword)))
                .isInstanceOfSatisfying(com.orivo.OS.exception.FieldValidationException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
                    assertThat(e.getFieldErrors()).containsOnlyKeys("password");
                    assertThat(e.getFieldErrors().get("password")).doesNotContain(longPassword);
                });

        verify(userRepository, never()).save(any());
        verify(userRepository, never()).saveAndFlush(any());
        verify(notificationPreferenceRepository, never()).save(any());
    }

    @Test
    void login_passwordRejectedByEncoder_returns401AndCountsFailure() {
        String longPassword = "\u20ac".repeat(40);
        User user = buildUser(UUID.randomUUID(), "alice@example.com", UserStatus.ACTIVE);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(longPassword, "encoded")).thenThrow(new IllegalArgumentException("too long"));

        assertThatThrownBy(() -> authService.login(loginRequest("alice@example.com", longPassword), "1.2.3.4"))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS));

        verify(loginAttemptService, never()).release(any());
        verify(jwtService, never()).generateAccessToken(any());
    }

    @Test
    void login_unknownEmailPasswordRejectedByEncoder_returns401AndCountsFailure() {
        String longPassword = "p".repeat(100);
        when(userRepository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.matches(longPassword, dummyHash())).thenThrow(new IllegalArgumentException("too long"));

        assertThatThrownBy(() -> authService.login(loginRequest("ghost@example.com", longPassword), "1.2.3.4"))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS));

        verify(loginAttemptService).tryAcquire("ghost@example.com", "1.2.3.4");
        verify(loginAttemptService, never()).release(any());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    // -------------------------------------------------------------------------
    // case-insensitive emails (BUG-063)
    // -------------------------------------------------------------------------

    @Test
    void register_mixedCaseEmailWithSpaces_storesTrimmedLowerCaseAndChecksNormalized() {
        when(userRepository.existsByEmail("bob@example.com")).thenReturn(false);
        when(passwordEncoder.encode("pw")).thenReturn("hashed");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(UUID.randomUUID());
            return u;
        });
        when(jwtService.generateAccessToken(any(User.class))).thenReturn("token");
        when(refreshTokenService.issue(any(User.class))).thenReturn("refresh-jwt");

        AuthResponse response = authService.register(registerRequest("  Bob@Example.COM ", "pw"));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("bob@example.com");
        assertThat(response.getEmail()).isEqualTo("bob@example.com");
        verify(userRepository).existsByEmail("bob@example.com");
        verify(userRepository, never()).save(any());
    }

    @Test
    void register_caseVariantOfExistingEmail_throwsEmailAlreadyExistsBeforeInsert() {
        when(userRepository.existsByEmail("alice@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(registerRequest("ALICE@Example.com", "pw")))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.EMAIL_ALREADY_EXISTS));

        verify(userRepository, never()).saveAndFlush(any());
        verifyNoInteractions(passwordEncoder, notificationPreferenceRepository, chatService,
                jwtService, refreshTokenService);
    }

    @Test
    void register_insertLosesRaceOnUsersEmailKey_throwsEmailAlreadyExists() {
        assertRaceMappedToEmailAlreadyExists("users_email_key");
    }

    @Test
    void register_insertLosesRaceOnLowerEmailIndex_throwsEmailAlreadyExists() {
        assertRaceMappedToEmailAlreadyExists("ux_users_email_lower");
    }

    @Test
    void register_insertViolatesOtherConstraint_rethrowsOriginalException() {
        DataIntegrityViolationException ex = violation("users_phone_check");
        when(userRepository.existsByEmail("bob@example.com")).thenReturn(false);
        when(passwordEncoder.encode("pw")).thenReturn("hashed");
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(ex);

        assertThatThrownBy(() -> authService.register(registerRequest("bob@example.com", "pw"))).isSameAs(ex);

        verifyNoInteractions(notificationPreferenceRepository, chatService, jwtService, refreshTokenService);
    }

    @Test
    void register_insertViolationWithoutConstraintName_rethrowsOriginalException() {
        DataIntegrityViolationException ex = new DataIntegrityViolationException("x");
        when(userRepository.existsByEmail("bob@example.com")).thenReturn(false);
        when(passwordEncoder.encode("pw")).thenReturn("hashed");
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(ex);

        assertThatThrownBy(() -> authService.register(registerRequest("bob@example.com", "pw"))).isSameAs(ex);
    }

    @Test
    void login_caseVariantEmail_findsUserViaRepositoryAndSucceeds() {
        User user = buildUser(UUID.randomUUID(), "alice@example.com", UserStatus.ACTIVE);
        when(userRepository.findByEmail("ALICE@Example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("password", "encoded")).thenReturn(true);
        when(jwtService.generateAccessToken(user)).thenReturn("access-token");
        when(refreshTokenService.issue(user)).thenReturn("refresh-jwt");

        AuthResponse response = authService.login(loginRequest("ALICE@Example.com", "password"), null);

        assertThat(response.getEmail()).isEqualTo("alice@example.com");
        assertThat(response.getUserId()).isEqualTo(user.getId());
    }

    private void assertRaceMappedToEmailAlreadyExists(String constraint) {
        when(userRepository.existsByEmail("bob@example.com")).thenReturn(false);
        when(passwordEncoder.encode("pw")).thenReturn("hashed");
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(violation(constraint));

        assertThatThrownBy(() -> authService.register(registerRequest("Bob@example.com", "pw")))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.EMAIL_ALREADY_EXISTS));

        verifyNoInteractions(notificationPreferenceRepository, chatService, jwtService, refreshTokenService);
    }

    private static DataIntegrityViolationException violation(String constraint) {
        return new DataIntegrityViolationException("could not execute statement",
                new org.hibernate.exception.ConstraintViolationException("dup", new java.sql.SQLException("x"), constraint));
    }

    private LoginAttemptService.Attempt stubAcquire(String email, String ip) {
        LoginAttemptService.Attempt attempt = new LoginAttemptService.Attempt(email, "email:" + email,
                java.time.Instant.parse("2026-12-11T00:00:00Z"), ip == null ? null : "ip:" + ip,
                ip == null ? null : java.time.Instant.parse("2026-12-11T00:00:00Z"));
        when(loginAttemptService.tryAcquire(email, ip)).thenReturn(attempt);
        return attempt;
    }

    private static String dummyHash() {
        return (String) org.springframework.test.util.ReflectionTestUtils.getField(AuthServiceImpl.class, "DUMMY_PASSWORD_HASH");
    }

    private User buildUser(UUID id, String email, UserStatus status) {
        return User.builder()
                .id(id)
                .email(email)
                .password("encoded")
                .fullName("Test User")
                .role(Role.CUSTOMER)
                .status(status)
                .build();
    }

    private LoginRequest loginRequest(String email, String password) {
        LoginRequest req = new LoginRequest();
        req.setEmail(email);
        req.setPassword(password);
        return req;
    }

    private RegisterRequest registerRequest(String email, String password) {
        RegisterRequest req = new RegisterRequest();
        req.setEmail(email);
        req.setPassword(password);
        req.setFullName("Test User");
        req.setPhone("0912345678");
        req.setCompanyName("Test Corp");
        req.setPrivacyPolicyAccepted(true);
        return req;
    }

    // -------------------------------------------------------------------------
    // register: country and language (US-126)
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "NULL,    NULL, VIETNAM, VI",
            "VIETNAM, NULL, VIETNAM, VI",
            "GLOBAL,  NULL, GLOBAL,  EN",
            "GLOBAL,  vi,   GLOBAL,  VI",
            "VIETNAM, en,   VIETNAM, EN"})
    void register_countryAndLanguage_areStored(String country, String language,
                                              CustomerCountry expectedCountry, EmailLanguage expectedLanguage) {
        RegisterRequest req = registerRequest("bob@example.com", "password1");
        req.setPrivacyPolicyAccepted(true);
        req.setCountry(country);
        req.setLanguage(language);
        when(passwordEncoder.encode("password1")).thenReturn("hashed");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        AuthResponse response = authService.register(req);

        ArgumentCaptor<NotificationPreference> preference = ArgumentCaptor.forClass(NotificationPreference.class);
        verify(notificationPreferenceRepository).save(preference.capture());
        assertThat(preference.getValue().getEmailLanguage()).isEqualTo(expectedLanguage);
        assertThat(preference.getValue().getUser().getCountry()).isEqualTo(expectedCountry);
        assertThat(response.getCountry()).isEqualTo(expectedCountry);
        assertThat(response.isCountryConfirmed()).isTrue();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {"global, NULL, country", "'', NULL, country", "GLOBAL, fr, language"})
    void register_badCountryOrLanguage_savesNothing(String country, String language, String field) {
        RegisterRequest req = registerRequest("bob@example.com", "password1");
        req.setPrivacyPolicyAccepted(true);
        req.setCountry(country);
        req.setLanguage(language);

        assertThatThrownBy(() -> authService.register(req))
                .isInstanceOfSatisfying(FieldValidationException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
                    assertThat(e.getFieldErrors()).containsOnlyKeys(field);
                });
        verifyNoInteractions(userRepository, notificationPreferenceRepository, chatService);
    }
}
