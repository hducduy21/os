package com.orivo.OS.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orivo.OS.dto.request.LoginRequest;
import com.orivo.OS.dto.request.RefreshTokenRequest;
import com.orivo.OS.dto.request.RegisterRequest;
import com.orivo.OS.dto.response.AuthResponse;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.GlobalExceptionHandler;
import com.orivo.OS.exception.RateLimitedException;
import com.orivo.OS.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link AuthController}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    @Mock
    private AuthService authService;

    @InjectMocks
    private AuthController authController;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(authController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    // -------------------------------------------------------------------------
    // POST /api/auth/login
    // -------------------------------------------------------------------------

    @Test
    void login_validCredentials_returns200WithTokens() throws Exception {
        AuthResponse authResponse = buildAuthResponse();
        when(authService.login(any(), any())).thenReturn(authResponse);

        LoginRequest req = new LoginRequest();
        req.setEmail("user@example.com");
        req.setPassword("password");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Login successful"))
                .andExpect(jsonPath("$.data.token").value("access-token"))
                .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.data.email").value("user@example.com"));
    }

    @Test
    void login_invalidCredentials_returns401() throws Exception {
        when(authService.login(any(), any())).thenThrow(new AppException(ErrorCode.INVALID_CREDENTIALS));

        LoginRequest req = new LoginRequest();
        req.setEmail("user@example.com");
        req.setPassword("wrong");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void login_bannedAccount_returns403() throws Exception {
        when(authService.login(any(), any())).thenThrow(new AppException(ErrorCode.ACCOUNT_BANNED));

        LoginRequest req = new LoginRequest();
        req.setEmail("banned@example.com");
        req.setPassword("password");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());
    }

    @Test
    void login_passesRemoteAddrAsClientIp() throws Exception {
        when(authService.login(any(), any())).thenReturn(buildAuthResponse());

        LoginRequest req = new LoginRequest();
        req.setEmail("user@example.com");
        req.setPassword("password");

        mockMvc.perform(post("/api/auth/login")
                        .with(r -> {
                            r.setRemoteAddr("203.0.113.7");
                            r.addHeader("X-Forwarded-For", "9.9.9.9");
                            return r;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk());

        verify(authService).login(any(LoginRequest.class), eq("203.0.113.7"));
    }

    @Test
    void login_throttled_returns429WithRetryAfterAndCode() throws Exception {
        when(authService.login(any(), any()))
                .thenThrow(new RateLimitedException(ErrorCode.TOO_MANY_LOGIN_ATTEMPTS, 840));

        LoginRequest req = new LoginRequest();
        req.setEmail("user@example.com");
        req.setPassword("password");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "840"))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("TOO_MANY_LOGIN_ATTEMPTS"));
    }

    // -------------------------------------------------------------------------
    // POST /api/auth/register
    // -------------------------------------------------------------------------

    @Test
    void register_newUser_returns201WithTokens() throws Exception {
        AuthResponse authResponse = buildAuthResponse();
        when(authService.register(any())).thenReturn(authResponse);

        RegisterRequest req = new RegisterRequest();
        req.setEmail("new@example.com");
        req.setPassword("password");
        req.setFullName("New User");
        req.setPhone("0912345678");
        req.setCompanyName("New Corp");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Registration successful"))
                .andExpect(jsonPath("$.data.token").value("access-token"));
    }

    @Test
    void register_duplicateEmail_returns409() throws Exception {
        when(authService.register(any())).thenThrow(new AppException(ErrorCode.EMAIL_ALREADY_EXISTS));

        RegisterRequest req = new RegisterRequest();
        req.setEmail("existing@example.com");
        req.setPassword("password");
        req.setFullName("Existing User");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false));
    }

    // -------------------------------------------------------------------------
    // POST /api/auth/refresh
    // -------------------------------------------------------------------------

    @Test
    void refreshToken_validToken_returns200WithNewTokens() throws Exception {
        AuthResponse authResponse = buildAuthResponse();
        when(authService.refreshToken(any())).thenReturn(authResponse);

        RefreshTokenRequest req = new RefreshTokenRequest();
        req.setRefreshToken("valid-refresh-token");

        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Token refreshed successfully"))
                .andExpect(jsonPath("$.data.token").value("access-token"));
    }

    @Test
    void refreshToken_expiredToken_returns401() throws Exception {
        when(authService.refreshToken(any())).thenThrow(new AppException(ErrorCode.REFRESH_TOKEN_EXPIRED));

        RefreshTokenRequest req = new RefreshTokenRequest();
        req.setRefreshToken("expired-token");

        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refreshToken_tokenNotFound_returns401() throws Exception {
        when(authService.refreshToken(any())).thenThrow(new AppException(ErrorCode.REFRESH_TOKEN_NOT_FOUND));

        RefreshTokenRequest req = new RefreshTokenRequest();
        req.setRefreshToken("unknown-token");

        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isUnauthorized());
    }

    // -------------------------------------------------------------------------
    // POST /api/auth/logout
    // -------------------------------------------------------------------------

    @Test
    void logout_validToken_returns200() throws Exception {
        doNothing().when(authService).logout(any());

        RefreshTokenRequest req = new RefreshTokenRequest();
        req.setRefreshToken("valid-refresh-token");

        mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Logged out successfully"));
    }

    @Test
    void logout_tokenNotFound_returns401() throws Exception {
        doThrow(new AppException(ErrorCode.REFRESH_TOKEN_NOT_FOUND))
                .when(authService).logout(any());

        RefreshTokenRequest req = new RefreshTokenRequest();
        req.setRefreshToken("missing-token");

        mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isUnauthorized());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private AuthResponse buildAuthResponse() {
        return AuthResponse.builder()
                .token("access-token")
                .tokenType("Bearer")
                .refreshToken("refresh-token")
                .userId(UUID.randomUUID())
                .email("user@example.com")
                .fullName("Test User")
                .role("CUSTOMER")
                .build();
    }
}
