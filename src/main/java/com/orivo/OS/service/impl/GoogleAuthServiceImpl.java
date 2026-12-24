package com.orivo.OS.service.impl;

import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.entity.enums.EmailLanguage;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.config.JwtService;
import com.orivo.OS.dto.request.GoogleAuthRequest;
import com.orivo.OS.dto.response.AuthResponse;
import com.orivo.OS.entity.NotificationPreference;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.NotificationPreferenceRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.CustomerCountries;
import com.orivo.OS.service.EmailNormalizer;
import com.orivo.OS.service.ChatService;
import com.orivo.OS.service.GoogleAuthService;
import com.orivo.OS.service.RefreshTokenService;
import com.orivo.OS.service.UserStatusPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.endpoint.RestClientAuthorizationCodeTokenResponseClient;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.security.oauth2.core.endpoint.OAuth2AccessTokenResponse;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationExchange;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationResponse;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Handles the server-side leg of the Google OAuth2 authorization code flow.
 * The frontend obtains the code and sends it here; this service exchanges it for user info.
 *
 * @author Claude Code
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class GoogleAuthServiceImpl implements GoogleAuthService {

    private final ClientRegistrationRepository clientRegistrationRepository;
    private final UserRepository userRepository;
    private final NotificationPreferenceRepository notificationPreferenceRepository;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final PasswordEncoder passwordEncoder;
    private final ChatService chatService;
    private final UserStatusPolicy userStatusPolicy;

    private final RestClientAuthorizationCodeTokenResponseClient tokenResponseClient =
            new RestClientAuthorizationCodeTokenResponseClient();
    private final DefaultOAuth2UserService oAuth2UserService = new DefaultOAuth2UserService();

    /**
     * Exchanges the Google authorization code for user info, then issues our own JWT tokens.
     * New users are registered with CUSTOMER role on first login, but only with privacy-policy consent
     * ({@code privacyPolicyAccepted=true}, US-13); otherwise 400 {@code PRIVACY_POLICY_NOT_ACCEPTED} and
     * nothing is created. Existing users sign in whatever the flag, and
     * their country and email language are never changed (US-126). A new account without a country in the request is
     * created as VIETNAM with {@code countryConfirmed=false}; the user confirms it through the profile update.
     *
     * @param request the authorization code and redirect URI sent by the frontend
     * @return access and refresh tokens along with user details
     */
    @Override
    @Transactional
    public AuthResponse googleAuth(GoogleAuthRequest request) {
        log.info("googleAuth - start");
        // before the exchange: a bad value must not use up the one-time code
        CustomerCountry country = CustomerCountries.parse(request.getCountry(), CustomerCountry.DEFAULT);
        EmailLanguage emailLanguage = CustomerCountries.emailLanguage(request.getLanguage(), country);
        // clients that still send a country have already asked for it; without one the user is asked after sign-in
        boolean countryConfirmed = request.getCountry() != null;

        ClientRegistration registration = clientRegistrationRepository.findByRegistrationId("google");

        // Build the authorization exchange — state must be consistent between request and response
        String state = UUID.randomUUID().toString();
        OAuth2AuthorizationRequest authorizationRequest = OAuth2AuthorizationRequest
                .authorizationCode()
                .clientId(registration.getClientId())
                .authorizationUri(registration.getProviderDetails().getAuthorizationUri())
                .redirectUri(request.getRedirectUri())
                .scopes(registration.getScopes())
                .state(state)
                .build();

        OAuth2AuthorizationResponse authorizationResponse = OAuth2AuthorizationResponse
                .success(request.getCode())
                .redirectUri(request.getRedirectUri())
                .state(state)
                .build();

        OAuth2AccessTokenResponse tokenResponse;
        OAuth2User oAuth2User;
        try {
            tokenResponse = tokenResponseClient.getTokenResponse(
                    new OAuth2AuthorizationCodeGrantRequest(
                            registration,
                            new OAuth2AuthorizationExchange(authorizationRequest, authorizationResponse)));

            oAuth2User = oAuth2UserService.loadUser(
                    new OAuth2UserRequest(registration, tokenResponse.getAccessToken()));
        } catch (OAuth2AuthorizationException | OAuth2AuthenticationException e) {
            log.error("googleAuth - Google OAuth2 exchange failed: {}", e.getMessage());
            throw new AppException(ErrorCode.GOOGLE_AUTH_FAILED);
        }

        String email = EmailNormalizer.normalize(oAuth2User.getAttribute("email"));
        String name = oAuth2User.getAttribute("name");

        Optional<User> existingUser = userRepository.findByEmail(email);
        User user;
        boolean isNewUser = existingUser.isEmpty();
        if (isNewUser) {
            if (!request.isPrivacyPolicyAccepted()) {
                // US-13 (Decree 13/2023): a first-time Google user must consent before the account exists
                log.warn("googleAuth - rejected: new user without privacy policy consent");
                throw new AppException(ErrorCode.PRIVACY_POLICY_NOT_ACCEPTED);
            }
            LocalDateTime now = AppTime.nowUtc();
            User newUser = User.builder()
                    .email(email)
                    .fullName(name != null ? name : email)
                    .password(passwordEncoder.encode(UUID.randomUUID().toString()))
                    .role(Role.CUSTOMER)
                    .country(country)
                    .countryConfirmed(countryConfirmed)
                    .status(UserStatus.ACTIVE)
                    .privacyPolicyAccepted(true)
                    .privacyPolicyAcceptedAt(now)
                    .build();
            user = userRepository.save(newUser);
            notificationPreferenceRepository.save(NotificationPreference.builder()
                    .user(user)
                    .emailLanguage(emailLanguage)
                    .emailLanguageFromCountry(!countryConfirmed && request.getLanguage() == null)
                    .build());
            chatService.createSupportChannel(user);
        } else {
            user = existingUser.get();
        }

        userStatusPolicy.check(user);

        String accessToken = jwtService.generateAccessToken(user);
        String refreshToken = refreshTokenService.issue(user);

        log.info("googleAuth - end");
        return AuthResponse.builder()
                .token(accessToken)
                .tokenType("Bearer")
                .refreshToken(refreshToken)
                .userId(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .role(user.getRole().name())
                .country(user.getCountry())
                .countryConfirmed(user.isCountryConfirmed())
                .build();
    }
}
