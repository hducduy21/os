package com.fis.OS.service.impl;

import com.fis.OS.config.JwtService;
import com.fis.OS.dto.request.LoginRequest;
import com.fis.OS.dto.request.RefreshTokenRequest;
import com.fis.OS.dto.request.RegisterRequest;
import com.fis.OS.dto.response.AuthResponse;
import com.fis.OS.entity.NotificationPreference;
import com.fis.OS.entity.User;
import com.fis.OS.entity.enums.Role;
import com.fis.OS.entity.enums.UserStatus;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.NotificationPreferenceRepository;
import com.fis.OS.repository.UserRepository;
import com.fis.OS.service.AuthService;
import com.fis.OS.service.ChatService;
import com.fis.OS.service.RefreshTokenService;
import com.fis.OS.service.UserStatusPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * Handles authentication flows and implements {@link UserDetailsService} for Spring Security.
 *
 * @author Claude Code
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuthServiceImpl implements AuthService, UserDetailsService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final NotificationPreferenceRepository notificationPreferenceRepository;
    private final ChatService chatService;
    private final UserStatusPolicy userStatusPolicy;

    /**
     * Loads a user by email for Spring Security authentication.
     *
     * @param email the user's email address
     * @return the UserDetails of the found user
     * @throws UsernameNotFoundException if no user with that email exists
     */
    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        log.info("loadUserByUsername - start");
        UserDetails user = userRepository.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("User not found: " + email));
        log.info("loadUserByUsername - end");
        return user;
    }

    /**
     * Authenticates a user with their email and password and returns JWT and refresh tokens.
     *
     * @param request login credentials
     * @return authentication response with both tokens and user details
     */
    @Override
    public AuthResponse login(LoginRequest request) {
        log.info("login - start");
        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new AppException(ErrorCode.INVALID_CREDENTIALS));

        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new AppException(ErrorCode.INVALID_CREDENTIALS);
        }

        userStatusPolicy.check(user);

        String accessToken = jwtService.generateAccessToken(user);
        String refreshToken = refreshTokenService.issue(user);
        log.info("login - end");
        return buildAuthResponse(accessToken, refreshToken, user);
    }

    /**
     * Registers a new customer account and returns JWT and refresh tokens.
     *
     * @param request registration details
     * @return authentication response with both tokens and new user details
     */
    @Override
    public AuthResponse register(RegisterRequest request) {
        log.info("register - start");
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new AppException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }

        LocalDateTime now = LocalDateTime.now();
        User user = User.builder()
                .email(request.getEmail())
                .password(passwordEncoder.encode(request.getPassword()))
                .fullName(request.getFullName())
                .phone(request.getPhone())
                .companyName(request.getCompanyName())
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .privacyPolicyAccepted(request.isPrivacyPolicyAccepted())
                .privacyPolicyAcceptedAt(request.isPrivacyPolicyAccepted() ? now : null)
                .build();

        User savedUser = userRepository.save(user);

        notificationPreferenceRepository.save(NotificationPreference.builder().user(savedUser).build());
        chatService.createSupportChannel(savedUser);

        String accessToken = jwtService.generateAccessToken(savedUser);
        String refreshToken = refreshTokenService.issue(savedUser);
        log.info("register - end");
        return buildAuthResponse(accessToken, refreshToken, savedUser);
    }

    /**
     * Exchanges a refresh token for a new access + refresh pair of the same session (stateless,
     * US-5). The presented refresh token is not revoked; the session is capped at
     * {@code auth_time + app.jwt.max-session}.
     *
     * @param request the current refresh token
     * @return new access token, new refresh token, and user details
     */
    @Override
    public AuthResponse refreshToken(RefreshTokenRequest request) {
        log.info("refreshToken - start");
        RefreshTokenService.RefreshedSession session = refreshTokenService.refresh(request.getRefreshToken());
        log.info("refreshToken - end");
        return buildAuthResponse(session.accessToken(), session.refreshToken(), session.user());
    }

    /**
     * Acknowledges a logout. Tokens are stateless, so nothing is revoked server-side and the token
     * is not inspected: the call always succeeds and the client discards its tokens (US-5).
     *
     * @param request the client's refresh token (ignored)
     */
    @Override
    public void logout(RefreshTokenRequest request) {
        log.info("logout - start");
        log.info("logout - end");
    }

    private AuthResponse buildAuthResponse(String accessToken, String refreshToken, User user) {
        return AuthResponse.builder()
                .token(accessToken)
                .tokenType("Bearer")
                .refreshToken(refreshToken)
                .userId(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .role(user.getRole().name())
                .build();
    }
}
