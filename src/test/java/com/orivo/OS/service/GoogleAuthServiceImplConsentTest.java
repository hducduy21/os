package com.orivo.OS.service;

import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.ParameterizedTest;
import com.orivo.OS.entity.NotificationPreference;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.config.JwtService;
import com.orivo.OS.dto.request.GoogleAuthRequest;
import com.orivo.OS.dto.response.AuthResponse;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.NotificationPreferenceRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.impl.GoogleAuthServiceImpl;
import com.orivo.OS.support.JvmZone;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.endpoint.RestClientAuthorizationCodeTokenResponseClient;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.endpoint.OAuth2AccessTokenResponse;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the privacy-policy consent rule of Google sign-in in {@link GoogleAuthServiceImpl} (US-13).
 * The Google token/user-info clients are replaced with mocks.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class GoogleAuthServiceImplConsentTest {

    @Mock
    private ClientRegistrationRepository clientRegistrationRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private NotificationPreferenceRepository notificationPreferenceRepository;
    @Mock
    private JwtService jwtService;
    @Mock
    private RefreshTokenService refreshTokenService;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private ChatService chatService;
    @Spy
    private UserStatusPolicy userStatusPolicy = new UserStatusPolicy();

    @InjectMocks
    private GoogleAuthServiceImpl service;

    private final RestClientAuthorizationCodeTokenResponseClient tokenClient =
            mock(RestClientAuthorizationCodeTokenResponseClient.class);
    private final DefaultOAuth2UserService userService = mock(DefaultOAuth2UserService.class);
    private final OAuth2User googleUser = mock(OAuth2User.class);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "tokenResponseClient", tokenClient);
        ReflectionTestUtils.setField(service, "oAuth2UserService", userService);
        when(clientRegistrationRepository.findByRegistrationId("google")).thenReturn(registration());
        when(tokenClient.getTokenResponse(any())).thenReturn(OAuth2AccessTokenResponse.withToken("at")
                .tokenType(OAuth2AccessToken.TokenType.BEARER).expiresIn(60).build());
        when(userService.loadUser(any())).thenReturn(googleUser);
        lenient().when(jwtService.generateAccessToken(any(User.class))).thenReturn("access");
        lenient().when(refreshTokenService.issue(any(User.class))).thenReturn("refresh");
    }

    @Test
    void googleAuth_newUserWithoutConsent_rejectedAndNothingCreated() {
        stubGoogleUser("new@example.com");
        when(userRepository.findByEmail("new@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.googleAuth(request(false)))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PRIVACY_POLICY_NOT_ACCEPTED);

        verify(userRepository, never()).save(any());
        verify(userRepository, never()).saveAndFlush(any());
        verifyNoInteractions(notificationPreferenceRepository, chatService, jwtService, refreshTokenService);
    }

    @Test
    void googleAuth_newUserWithConsent_createdWithConsentStoredAndTokensIssued() {
        stubGoogleUser("new@example.com");
        when(userRepository.findByEmail("new@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode(any())).thenReturn("hashed");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(UUID.randomUUID());
            return u;
        });

        LocalDateTime before = JvmZone.utcNow();
        AuthResponse response = service.googleAuth(request(true));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().isPrivacyPolicyAccepted()).isTrue();
        assertThat(saved.getValue().getPrivacyPolicyAcceptedAt()).isBetween(before, JvmZone.utcNow());
        assertThat(response.getToken()).isEqualTo("access");
        verify(notificationPreferenceRepository).save(any());
        verify(chatService).createSupportChannel(saved.getValue());
    }

    @Test
    void googleAuth_existingUserWithConsentFalse_signsInAndRecordUnchanged() {
        User existing = User.builder().id(UUID.randomUUID()).email("alice@example.com").password("x")
                .fullName("Alice").role(Role.CUSTOMER).status(UserStatus.ACTIVE)
                .privacyPolicyAccepted(false).build();
        stubGoogleUser("alice@example.com");
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(existing));

        AuthResponse response = service.googleAuth(request(false));

        assertThat(response.getUserId()).isEqualTo(existing.getId());
        assertThat(response.getToken()).isEqualTo("access");
        assertThat(existing.isPrivacyPolicyAccepted()).isFalse();
        assertThat(existing.getPrivacyPolicyAcceptedAt()).isNull();
        verify(userRepository, never()).save(any());
        verify(notificationPreferenceRepository, never()).save(any());
        verify(chatService, never()).createSupportChannel(any());
    }

    private void stubGoogleUser(String email) {
        when(googleUser.getAttribute("email")).thenReturn(email);
        when(googleUser.getAttribute("name")).thenReturn("Some User");
    }

    private static GoogleAuthRequest request(boolean consent) {
        GoogleAuthRequest req = new GoogleAuthRequest();
        req.setCode("code");
        req.setRedirectUri("http://localhost/callback");
        req.setPrivacyPolicyAccepted(consent);
        return req;
    }

    private static ClientRegistration registration() {
        return ClientRegistration.withRegistrationId("google")
                .clientId("cid")
                .clientSecret("secret")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("http://localhost/callback")
                .scope("email", "profile")
                .authorizationUri("https://accounts.example/auth")
                .tokenUri("https://accounts.example/token")
                .userInfoUri("https://accounts.example/userinfo")
                .userNameAttributeName("sub")
                .build();
    }

    // ---------------------------------------------------------------- country and language (US-126)

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "NULL,    NULL, VIETNAM, VI, false, true",
            "NULL,    en,   VIETNAM, EN, false, false",
            "NULL,    vi,   VIETNAM, VI, false, false",
            "VIETNAM, NULL, VIETNAM, VI, true,  false",
            "GLOBAL,  NULL, GLOBAL,  EN, true,  false",
            "GLOBAL,  vi,   GLOBAL,  VI, true,  false"})
    void googleAuth_newUser_storesCountryAndLanguage(String country, String language,
                                                    CustomerCountry expectedCountry, EmailLanguage expectedLanguage,
                                                    boolean confirmed, boolean languageFromCountry) {
        stubGoogleUser("new@example.com");
        when(userRepository.findByEmail("new@example.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        GoogleAuthRequest req = request(true);
        req.setCountry(country);
        req.setLanguage(language);

        AuthResponse response = service.googleAuth(req);

        ArgumentCaptor<NotificationPreference> preference = ArgumentCaptor.forClass(NotificationPreference.class);
        verify(notificationPreferenceRepository).save(preference.capture());
        assertThat(preference.getValue().getEmailLanguage()).isEqualTo(expectedLanguage);
        assertThat(preference.getValue().getUser().getCountry()).isEqualTo(expectedCountry);
        assertThat(preference.getValue().getUser().isCountryConfirmed()).isEqualTo(confirmed);
        assertThat(preference.getValue().isEmailLanguageFromCountry()).isEqualTo(languageFromCountry);
        assertThat(response.getCountry()).isEqualTo(expectedCountry);
        assertThat(response.isCountryConfirmed()).isEqualTo(confirmed);
        assertThat(response.getToken()).isEqualTo("access");
    }

    @Test
    void googleAuth_existingUser_keepsStoredCountry() {
        User existing = User.builder().id(UUID.randomUUID()).email("alice@example.com").password("x")
                .fullName("Alice").role(Role.CUSTOMER).status(UserStatus.ACTIVE)
                .country(CustomerCountry.VIETNAM).build();
        stubGoogleUser("alice@example.com");
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(existing));
        GoogleAuthRequest req = request(false);
        req.setCountry("GLOBAL");
        req.setLanguage("en");

        AuthResponse response = service.googleAuth(req);

        assertThat(response.getCountry()).isEqualTo(CustomerCountry.VIETNAM);
        assertThat(response.isCountryConfirmed()).isTrue();
        assertThat(existing.getCountry()).isEqualTo(CustomerCountry.VIETNAM);
        verify(userRepository, never()).save(any());
        verifyNoInteractions(notificationPreferenceRepository, chatService);
    }
}
