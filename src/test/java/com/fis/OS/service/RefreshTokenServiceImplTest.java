package com.fis.OS.service;

import com.fis.OS.entity.RefreshToken;
import com.fis.OS.entity.User;
import com.fis.OS.entity.enums.Role;
import com.fis.OS.entity.enums.UserStatus;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.RefreshTokenRepository;
import com.fis.OS.service.impl.RefreshTokenServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link RefreshTokenServiceImpl}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceImplTest {

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @InjectMocks
    private RefreshTokenServiceImpl refreshTokenService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(refreshTokenService, "refreshExpiration", 604_800_000L);
    }

    // -------------------------------------------------------------------------
    // createRefreshToken
    // -------------------------------------------------------------------------

    @Test
    void createRefreshToken_deletesExistingTokenAndSavesNew() {
        User user = buildUser();
        RefreshToken saved = buildToken(user, LocalDateTime.now().plusDays(7));
        doNothing().when(refreshTokenRepository).deleteByUser(user);
        when(refreshTokenRepository.save(any())).thenReturn(saved);

        RefreshToken result = refreshTokenService.createRefreshToken(user);

        verify(refreshTokenRepository).deleteByUser(user);
        verify(refreshTokenRepository).save(any(RefreshToken.class));
        assertThat(result).isNotNull();
    }

    @Test
    void createRefreshToken_tokenIsUuidFormat() {
        User user = buildUser();
        when(refreshTokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        RefreshToken result = refreshTokenService.createRefreshToken(user);

        assertThat(result.getToken()).matches(
                "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    }

    @Test
    void createRefreshToken_expiryDateIsInFuture() {
        User user = buildUser();
        when(refreshTokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        RefreshToken result = refreshTokenService.createRefreshToken(user);

        assertThat(result.getExpiryDate()).isAfter(LocalDateTime.now());
    }

    // -------------------------------------------------------------------------
    // verifyExpiration
    // -------------------------------------------------------------------------

    @Test
    void verifyExpiration_validToken_returnsToken() {
        User user = buildUser();
        RefreshToken token = buildToken(user, LocalDateTime.now().plusDays(7));

        RefreshToken result = refreshTokenService.verifyExpiration(token);

        assertThat(result).isSameAs(token);
        verify(refreshTokenRepository, never()).delete(any());
    }

    @Test
    void verifyExpiration_expiredToken_deletesAndThrows() {
        User user = buildUser();
        RefreshToken token = buildToken(user, LocalDateTime.now().minusDays(1));

        assertThatThrownBy(() -> refreshTokenService.verifyExpiration(token))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.REFRESH_TOKEN_EXPIRED);

        verify(refreshTokenRepository).delete(token);
    }

    // -------------------------------------------------------------------------
    // findByToken
    // -------------------------------------------------------------------------

    @Test
    void findByToken_existingToken_returnsOptionalWithToken() {
        User user = buildUser();
        RefreshToken token = buildToken(user, LocalDateTime.now().plusDays(7));
        when(refreshTokenRepository.findByToken("abc-token")).thenReturn(Optional.of(token));

        Optional<RefreshToken> result = refreshTokenService.findByToken("abc-token");

        assertThat(result).isPresent().contains(token);
    }

    @Test
    void findByToken_missingToken_returnsEmpty() {
        when(refreshTokenRepository.findByToken("missing")).thenReturn(Optional.empty());

        Optional<RefreshToken> result = refreshTokenService.findByToken("missing");

        assertThat(result).isEmpty();
    }

    // -------------------------------------------------------------------------
    // deleteByUser
    // -------------------------------------------------------------------------

    @Test
    void deleteByUser_invokesRepository() {
        User user = buildUser();

        refreshTokenService.deleteByUser(user);

        verify(refreshTokenRepository).deleteByUser(user);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private User buildUser() {
        return User.builder()
                .id(1L)
                .email("user@example.com")
                .password("encoded")
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .build();
    }

    private RefreshToken buildToken(User user, LocalDateTime expiry) {
        return RefreshToken.builder()
                .id(1L)
                .token("test-uuid-token")
                .user(user)
                .expiryDate(expiry)
                .build();
    }
}
