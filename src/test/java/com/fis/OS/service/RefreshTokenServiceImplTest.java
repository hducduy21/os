package com.fis.OS.service;

import com.fis.OS.config.JwtService;
import com.fis.OS.entity.User;
import com.fis.OS.entity.enums.Role;
import com.fis.OS.entity.enums.UserStatus;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.UserRepository;
import com.fis.OS.service.impl.RefreshTokenServiceImpl;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link RefreshTokenServiceImpl}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceImplTest {

    @Mock
    private JwtService jwtService;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private RefreshTokenServiceImpl refreshTokenService;

    // -------------------------------------------------------------------------
    // createRefreshToken
    // -------------------------------------------------------------------------

    @Test
    void createRefreshToken_delegatesToJwtService() {
        User user = buildUser();
        when(jwtService.generateRefreshToken(user)).thenReturn("jwt-refresh-token");

        String result = refreshTokenService.createRefreshToken(user);

        verify(jwtService).generateRefreshToken(user);
        assertThat(result).isEqualTo("jwt-refresh-token");
    }

    // -------------------------------------------------------------------------
    // validateRefreshToken
    // -------------------------------------------------------------------------

    @Test
    void validateRefreshToken_validToken_returnsUser() {
        User user = buildUser();
        when(jwtService.isRefreshToken("valid-token")).thenReturn(true);
        when(jwtService.extractUsername("valid-token")).thenReturn("user@example.com");
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));

        User result = refreshTokenService.validateRefreshToken("valid-token");

        assertThat(result).isSameAs(user);
    }

    @Test
    void validateRefreshToken_notRefreshType_throwsInvalidToken() {
        when(jwtService.isRefreshToken("access-token")).thenReturn(false);

        assertThatThrownBy(() -> refreshTokenService.validateRefreshToken("access-token"))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_TOKEN);
    }

    @Test
    void validateRefreshToken_expiredToken_throwsRefreshTokenExpired() {
        when(jwtService.isRefreshToken("expired-token")).thenThrow(ExpiredJwtException.class);

        assertThatThrownBy(() -> refreshTokenService.validateRefreshToken("expired-token"))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.REFRESH_TOKEN_EXPIRED);
    }

    @Test
    void validateRefreshToken_malformedToken_throwsInvalidToken() {
        when(jwtService.isRefreshToken("bad-token")).thenThrow(JwtException.class);

        assertThatThrownBy(() -> refreshTokenService.validateRefreshToken("bad-token"))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_TOKEN);
    }

    @Test
    void validateRefreshToken_userNotFound_throwsRefreshTokenNotFound() {
        when(jwtService.isRefreshToken("orphan-token")).thenReturn(true);
        when(jwtService.extractUsername("orphan-token")).thenReturn("ghost@example.com");
        when(userRepository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> refreshTokenService.validateRefreshToken("orphan-token"))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.REFRESH_TOKEN_NOT_FOUND);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private User buildUser() {
        return User.builder()
                .id(java.util.UUID.randomUUID())
                .email("user@example.com")
                .password("encoded")
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .build();
    }
}
