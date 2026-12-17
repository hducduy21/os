package com.orivo.OS.service;

import com.orivo.OS.config.JwtService;
import com.orivo.OS.dto.request.GoogleAuthRequest;
import com.orivo.OS.dto.response.AuthResponse;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the email normalization of Google sign-in in {@link GoogleAuthServiceImpl} (BUG-063).
 * The Google token/user-info clients are replaced with mocks.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class GoogleAuthServiceImplEmailTest {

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
        when(jwtService.generateAccessToken(any(User.class))).thenReturn("access");
        when(refreshTokenService.issue(any(User.class))).thenReturn("refresh");
    }

    @Test
    void googleAuth_newUserWithMixedCaseEmail_storesNormalizedEmail() {
        when(googleUser.getAttribute("email")).thenReturn(" New.User@Gmail.COM ");
        when(googleUser.getAttribute("name")).thenReturn("New User");
        when(userRepository.findByEmail("new.user@gmail.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode(any())).thenReturn("hashed");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(UUID.randomUUID());
            return u;
        });

        LocalDateTime before = JvmZone.utcNow();
        AuthResponse response;
        try (JvmZone zone = JvmZone.vietnam()) {
            response = service.googleAuth(request());
        }

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("new.user@gmail.com");
        assertThat(saved.getValue().getPrivacyPolicyAcceptedAt()).isBetween(before, JvmZone.utcNow());
        assertThat(response.getEmail()).isEqualTo("new.user@gmail.com");
        verify(chatService).createSupportChannel(saved.getValue());
    }

    @Test
    void googleAuth_existingUserCaseVariant_reusesAccountWithoutInsert() {
        User existing = User.builder().id(UUID.randomUUID()).email("alice@example.com").password("x")
                .fullName("Alice").role(Role.CUSTOMER).status(UserStatus.ACTIVE).build();
        when(googleUser.getAttribute("email")).thenReturn("ALICE@Example.com");
        when(googleUser.getAttribute("name")).thenReturn("Alice");
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(existing));

        AuthResponse response = service.googleAuth(request());

        assertThat(response.getUserId()).isEqualTo(existing.getId());
        assertThat(response.getEmail()).isEqualTo("alice@example.com");
        verify(userRepository, never()).save(any());
        verify(notificationPreferenceRepository, never()).save(any());
    }

    private static GoogleAuthRequest request() {
        GoogleAuthRequest req = new GoogleAuthRequest();
        req.setCode("code");
        req.setRedirectUri("http://localhost/callback");
        req.setPrivacyPolicyAccepted(true);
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
}
