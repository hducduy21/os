package com.fis.OS.service;

import com.fis.OS.config.JwtService;
import com.fis.OS.config.TokenType;
import io.jsonwebtoken.Claims;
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
        stubClaims("valid-token", "user@example.com", TokenType.REFRESH);
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));

        User result = refreshTokenService.validateRefreshToken("valid-token");

        assertThat(result).isSameAs(user);
        verify(jwtService, times(1)).parse("valid-token");
    }

    @Test
    void validateRefreshToken_accessToken_throwsInvalidToken() {
        stubClaims("access-token", "user@example.com", TokenType.ACCESS);

        assertInvalid("access-token", ErrorCode.INVALID_TOKEN);
        verifyNoInteractions(userRepository);
    }

    @Test
    void validateRefreshToken_untypedLegacyToken_throwsInvalidToken() {
        Claims claims = mock(Claims.class);
        when(jwtService.parse("legacy")).thenReturn(claims);
        when(jwtService.tokenTypeOf(claims)).thenReturn(Optional.empty());

        assertInvalid("legacy", ErrorCode.INVALID_TOKEN);
        verifyNoInteractions(userRepository);
    }

    @Test
    void validateRefreshToken_blankSubject_throwsInvalidToken() {
        stubClaims("no-sub", " ", TokenType.REFRESH);

        assertInvalid("no-sub", ErrorCode.INVALID_TOKEN);
    }

    @Test
    void validateRefreshToken_nullOrBlankToken_throwsInvalidToken() {
        assertInvalid(null, ErrorCode.INVALID_TOKEN);
        assertInvalid("  ", ErrorCode.INVALID_TOKEN);
        verifyNoInteractions(jwtService);
    }

    @Test
    void validateRefreshToken_expiredToken_throwsRefreshTokenExpired() {
        when(jwtService.parse("expired-token")).thenThrow(ExpiredJwtException.class);

        assertInvalid("expired-token", ErrorCode.REFRESH_TOKEN_EXPIRED);
    }

    @Test
    void validateRefreshToken_malformedToken_throwsInvalidToken() {
        when(jwtService.parse("bad-token")).thenThrow(JwtException.class);

        assertInvalid("bad-token", ErrorCode.INVALID_TOKEN);
    }

    @Test
    void validateRefreshToken_userNotFound_throwsRefreshTokenNotFound() {
        stubClaims("orphan-token", "ghost@example.com", TokenType.REFRESH);
        when(userRepository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

        assertInvalid("orphan-token", ErrorCode.REFRESH_TOKEN_NOT_FOUND);
    }

    private void stubClaims(String token, String subject, TokenType type) {
        Claims claims = mock(Claims.class);
        lenient().when(claims.getSubject()).thenReturn(subject);
        when(jwtService.parse(token)).thenReturn(claims);
        when(jwtService.tokenTypeOf(claims)).thenReturn(Optional.of(type));
    }

    private void assertInvalid(String token, ErrorCode expected) {
        assertThatThrownBy(() -> refreshTokenService.validateRefreshToken(token))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(expected);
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
