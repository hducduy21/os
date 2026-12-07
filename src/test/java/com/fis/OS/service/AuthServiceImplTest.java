package com.fis.OS.service;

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
import com.fis.OS.service.ChatService;
import com.fis.OS.service.impl.AuthServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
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
        when(refreshTokenService.createRefreshToken(user)).thenReturn("refresh-jwt");

        AuthResponse response = authService.login(req);

        assertThat(response.getToken()).isEqualTo("access-token");
        assertThat(response.getRefreshToken()).isEqualTo("refresh-jwt");
        assertThat(response.getEmail()).isEqualTo("alice@example.com");
        assertThat(response.getRole()).isEqualTo("CUSTOMER");
        assertThat(response.getTokenType()).isEqualTo("Bearer");
    }

    @Test
    void login_unknownEmail_throwsInvalidCredentials() {
        when(userRepository.findByEmail(anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(loginRequest("x@x.com", "pw")))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_CREDENTIALS);
    }

    @Test
    void login_wrongPassword_throwsInvalidCredentials() {
        User user = buildUser(UUID.randomUUID(), "alice@example.com", UserStatus.ACTIVE);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", "encoded")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(loginRequest("alice@example.com", "wrong")))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_CREDENTIALS);
    }

    @Test
    void login_bannedAccount_throwsAccountBanned() {
        User user = buildUser(UUID.randomUUID(), "alice@example.com", UserStatus.BANNED);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("pw", "encoded")).thenReturn(true);

        assertThatThrownBy(() -> authService.login(loginRequest("alice@example.com", "pw")))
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

        assertThatThrownBy(() -> authService.login(loginRequest("alice@example.com", "pw")))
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
        when(userRepository.save(any(User.class))).thenReturn(savedUser);
        when(notificationPreferenceRepository.save(any(NotificationPreference.class)))
                .thenReturn(NotificationPreference.builder().user(savedUser).build());
        when(jwtService.generateAccessToken(savedUser)).thenReturn("access-token");
        when(refreshTokenService.createRefreshToken(savedUser)).thenReturn("refresh-jwt");

        AuthResponse response = authService.register(req);

        assertThat(response.getEmail()).isEqualTo("bob@example.com");
        assertThat(response.getRole()).isEqualTo("CUSTOMER");
        verify(notificationPreferenceRepository).save(any(NotificationPreference.class));
    }

    @Test
    void register_existingEmail_throwsEmailAlreadyExists() {
        when(userRepository.existsByEmail("existing@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(registerRequest("existing@example.com", "pw")))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.EMAIL_ALREADY_EXISTS);

        verify(userRepository, never()).save(any());
    }

    @Test
    void register_newUser_hasCustomerRole() {
        RegisterRequest req = registerRequest("new@example.com", "pw");
        when(userRepository.existsByEmail("new@example.com")).thenReturn(false);
        when(passwordEncoder.encode("pw")).thenReturn("hashed");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            assertThat(u.getRole()).isEqualTo(Role.CUSTOMER);
            assertThat(u.getStatus()).isEqualTo(UserStatus.ACTIVE);
            return buildUser(UUID.randomUUID(), "new@example.com", UserStatus.ACTIVE);
        });
        when(notificationPreferenceRepository.save(any())).thenReturn(null);
        when(jwtService.generateAccessToken(any(User.class))).thenReturn("token");
        when(refreshTokenService.createRefreshToken(any(User.class))).thenReturn("refresh-jwt");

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

        when(refreshTokenService.validateRefreshToken("old-refresh-jwt")).thenReturn(user);
        when(jwtService.generateAccessToken(user)).thenReturn("new-access-token");
        when(refreshTokenService.createRefreshToken(user)).thenReturn("new-refresh-jwt");

        AuthResponse response = authService.refreshToken(req);

        assertThat(response.getToken()).isEqualTo("new-access-token");
        assertThat(response.getRefreshToken()).isEqualTo("new-refresh-jwt");
    }

    @Test
    void refreshToken_invalidToken_throwsFromService() {
        RefreshTokenRequest req = new RefreshTokenRequest();
        req.setRefreshToken("bad-token");
        when(refreshTokenService.validateRefreshToken("bad-token"))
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
    void logout_validToken_completesWithoutError() {
        User user = buildUser(UUID.randomUUID(), "alice@example.com", UserStatus.ACTIVE);
        RefreshTokenRequest req = new RefreshTokenRequest();
        req.setRefreshToken("refresh-jwt");

        when(refreshTokenService.validateRefreshToken("refresh-jwt")).thenReturn(user);

        authService.logout(req);

        verify(refreshTokenService).validateRefreshToken("refresh-jwt");
    }

    @Test
    void logout_invalidToken_throwsFromService() {
        RefreshTokenRequest req = new RefreshTokenRequest();
        req.setRefreshToken("missing");
        when(refreshTokenService.validateRefreshToken("missing"))
                .thenThrow(new AppException(ErrorCode.REFRESH_TOKEN_NOT_FOUND));

        assertThatThrownBy(() -> authService.logout(req))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.REFRESH_TOKEN_NOT_FOUND);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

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
        return req;
    }
}
