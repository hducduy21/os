package com.orivo.OS.service;

import com.orivo.OS.config.JwtService;
import com.orivo.OS.config.TokenType;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.impl.RefreshTokenServiceImpl;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link RefreshTokenServiceImpl} (US-5). Uses a real {@link JwtService} driven by a
 * mutable fixed clock so signatures, expiry and the 30-day session cap are exercised for real;
 * repository and status policy are mocked.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceImplTest {

    private static final String SECRET = "unit-test-only-dummy-jwt-secret-not-for-real-use-0123456789-abcdefghijklmnopqrstuvwxyz";
    private static final long ACCESS_MS = 900_000L;
    private static final long REFRESH_MS = 604_800_000L;
    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserStatusPolicy userStatusPolicy;

    private MutableClock clock;
    private JwtService jwtService;
    private RefreshTokenServiceImpl service;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(T0);
        jwtService = new JwtService(clock);
        ReflectionTestUtils.setField(jwtService, "jwtSecret", SECRET);
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", ACCESS_MS);
        ReflectionTestUtils.setField(jwtService, "jwtRefreshExpiration", REFRESH_MS);
        ReflectionTestUtils.setField(jwtService, "maxSession", Duration.ofDays(30));
        service = new RefreshTokenServiceImpl(jwtService, userRepository, userStatusPolicy, clock);
    }

    // ----------------------------------------------------------------- issue

    @Test
    void issue_newSession_carriesRefreshClaimsAndAuthTimeNow() {
        Claims claims = jwtService.parse(service.issue(buildUser()));

        assertThat(jwtService.tokenTypeOf(claims)).contains(TokenType.REFRESH);
        assertThat(claims.getSubject()).isEqualTo("user@example.com");
        assertThat(claims.getId()).isNotBlank();
        assertThat(jwtService.authTimeOf(claims)).contains(T0);
        assertThat(claims.getExpiration().toInstant()).isEqualTo(T0.plusMillis(REFRESH_MS));
    }

    @Test
    void issue_twice_producesDifferentJti() {
        User user = buildUser();

        assertThat(jwtService.parse(service.issue(user)).getId())
                .isNotEqualTo(jwtService.parse(service.issue(user)).getId());
    }

    // --------------------------------------------------------------- refresh

    @Test
    void refresh_validToken_returnsNewPairWithSameAuthTime() {
        User user = buildUser();
        String old = service.issue(user);
        Claims oldClaims = jwtService.parse(old);
        clock.advance(Duration.ofDays(2));
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));

        RefreshTokenService.RefreshedSession session = service.refresh(old);

        assertThat(session.user()).isSameAs(user);
        Claims access = jwtService.parse(session.accessToken());
        Claims refresh = jwtService.parse(session.refreshToken());
        assertThat(jwtService.tokenTypeOf(access)).contains(TokenType.ACCESS);
        assertThat(jwtService.tokenTypeOf(refresh)).contains(TokenType.REFRESH);
        assertThat(jwtService.authTimeOf(refresh)).isEqualTo(jwtService.authTimeOf(oldClaims)).contains(T0);
        assertThat(refresh.getId()).isNotEqualTo(oldClaims.getId());
        assertThat(refresh.getExpiration().toInstant()).isEqualTo(clock.instant().plusMillis(REFRESH_MS));
        verify(userStatusPolicy).check(user);
    }

    @Test
    void refresh_oldTokenStillUsable_notRevoked() {
        User user = buildUser();
        String old = service.issue(user);
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));

        service.refresh(old);
        RefreshTokenService.RefreshedSession second = service.refresh(old);

        assertThat(second.refreshToken()).isNotBlank();
    }

    @Test
    void refresh_nearSessionCap_expIsCappedAtAuthTimePlusMaxSession() {
        User user = buildUser();
        String token = oldLongLived(user);
        // 28 days later: now + 7d would exceed auth_time + 30d, so exp must be capped at day 30.
        clock.advance(Duration.ofDays(28));
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));

        Claims refresh = jwtService.parse(service.refresh(token).refreshToken());

        assertThat(refresh.getExpiration().toInstant()).isEqualTo(T0.plus(Duration.ofDays(30)));
    }

    @Test
    void refresh_oneSecondBeforeCap_isAccepted() {
        User user = buildUser();
        String token = oldLongLived(user);
        clock.set(T0.plus(Duration.ofDays(30)).minusSeconds(1));
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));

        RefreshTokenService.RefreshedSession session = service.refresh(token);

        assertThat(jwtService.authTimeOf(jwtService.parse(session.refreshToken()))).contains(T0);
    }

    @Test
    void refresh_exactlyAtCap_throwsRefreshTokenExpired() {
        String token = signedRefresh(UUID.randomUUID().toString(), T0.getEpochSecond(), T0.plus(Duration.ofDays(31)));
        clock.set(T0.plus(Duration.ofDays(30)));

        assertRejected(token, ErrorCode.REFRESH_TOKEN_EXPIRED);
        verifyNoInteractions(userRepository, userStatusPolicy);
    }

    @Test
    void refresh_afterCap_throwsRefreshTokenExpired() {
        String token = signedRefresh(UUID.randomUUID().toString(), T0.getEpochSecond(), T0.plus(Duration.ofDays(40)));
        clock.set(T0.plus(Duration.ofDays(35)));

        assertRejected(token, ErrorCode.REFRESH_TOKEN_EXPIRED);
    }

    @Test
    void refresh_jwtExpired_throwsRefreshTokenExpired() {
        String token = service.issue(buildUser());
        clock.advance(Duration.ofDays(8));

        assertRejected(token, ErrorCode.REFRESH_TOKEN_EXPIRED);
        verifyNoInteractions(userRepository);
    }

    @Test
    void refresh_legacyTokenWithoutJtiAndAuthTime_throwsInvalidToken() {
        String legacy = Jwts.builder().subject("user@example.com")
                .claim("type", "refresh")
                .expiration(Date.from(T0.plus(Duration.ofDays(1))))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes()))
                .compact();

        assertRejected(legacy, ErrorCode.INVALID_TOKEN);
        verifyNoInteractions(userRepository, userStatusPolicy);
    }

    @Test
    void refresh_tokenWithoutAuthTime_throwsInvalidToken() {
        String token = signedRefresh(UUID.randomUUID().toString(), null, T0.plus(Duration.ofDays(1)));

        assertRejected(token, ErrorCode.INVALID_TOKEN);
    }

    @Test
    void refresh_tokenWithoutJti_throwsInvalidToken() {
        String token = signedRefresh(null, T0.getEpochSecond(), T0.plus(Duration.ofDays(1)));

        assertRejected(token, ErrorCode.INVALID_TOKEN);
    }

    @Test
    void refresh_accessToken_throwsInvalidToken() {
        String access = jwtService.generateAccessToken(buildUser());

        assertRejected(access, ErrorCode.INVALID_TOKEN);
        verifyNoInteractions(userRepository);
    }

    @Test
    void refresh_untypedToken_throwsInvalidToken() {
        String token = Jwts.builder().subject("user@example.com").id("x")
                .claim("auth_time", T0.getEpochSecond())
                .expiration(Date.from(T0.plus(Duration.ofDays(1))))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes()))
                .compact();

        assertRejected(token, ErrorCode.INVALID_TOKEN);
    }

    @Test
    void refresh_malformedTamperedOrForeignKey_throwsInvalidToken() {
        String valid = service.issue(buildUser());
        String tampered = valid.substring(0, valid.length() - 3) + (valid.endsWith("AAA") ? "BBB" : "AAA");
        String foreign = Jwts.builder().subject("user@example.com")
                .expiration(Date.from(T0.plus(Duration.ofDays(1))))
                .signWith(Keys.hmacShaKeyFor("another-secret-another-secret-another-secret-123".getBytes()))
                .compact();

        assertRejected("not.a.jwt", ErrorCode.INVALID_TOKEN);
        assertRejected(tampered, ErrorCode.INVALID_TOKEN);
        assertRejected(foreign, ErrorCode.INVALID_TOKEN);
    }

    @Test
    void refresh_nullOrBlank_throwsInvalidToken() {
        assertRejected(null, ErrorCode.INVALID_TOKEN);
        assertRejected("  ", ErrorCode.INVALID_TOKEN);
        verifyNoInteractions(userRepository);
    }

    @Test
    void refresh_userNotFound_throwsRefreshTokenNotFound() {
        String token = service.issue(buildUser());
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.empty());

        assertRejected(token, ErrorCode.REFRESH_TOKEN_NOT_FOUND);
        verifyNoInteractions(userStatusPolicy);
    }

    @Test
    void refresh_bannedUser_throwsAccountBanned() {
        User user = buildUser();
        user.setStatus(UserStatus.BANNED);
        String token = service.issue(user);
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        doThrow(new AppException(ErrorCode.ACCOUNT_BANNED)).when(userStatusPolicy).check(user);

        assertRejected(token, ErrorCode.ACCOUNT_BANNED);
    }

    @Test
    void refresh_inactiveUser_throwsAccountDisabled() {
        User user = buildUser();
        user.setStatus(UserStatus.INACTIVE);
        String token = service.issue(user);
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        doThrow(new AppException(ErrorCode.ACCOUNT_DISABLED)).when(userStatusPolicy).check(user);

        assertRejected(token, ErrorCode.ACCOUNT_DISABLED);
    }

    // ------------------------------------------------- validateRefreshToken

    @Test
    void validateRefreshToken_validToken_returnsUserWithoutIssuing() {
        User user = buildUser();
        String token = service.issue(user);
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));

        assertThat(service.validateRefreshToken(token)).isSameAs(user);
        verify(userStatusPolicy).check(user);
    }

    @Test
    void validateRefreshToken_legacyToken_throwsInvalidToken() {
        String legacy = signedRefresh(null, null, T0.plus(Duration.ofDays(1)));

        assertThatThrownBy(() -> service.validateRefreshToken(legacy))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_TOKEN);
        verify(userStatusPolicy, never()).check(any());
    }

    // --------------------------------------------------------------- helpers

    /** Refresh token issued at T0 with a 30 d lifetime so the cap, not the JWT exp, is what is tested. */
    private String oldLongLived(User user) {
        return signedRefresh(UUID.randomUUID().toString(), T0.getEpochSecond(), T0.plus(Duration.ofDays(30)));
    }

    private String signedRefresh(String jti, Long authTime, Instant exp) {
        var builder = Jwts.builder().subject("user@example.com").claim("type", "refresh")
                .issuedAt(Date.from(T0)).expiration(Date.from(exp));
        if (jti != null) {
            builder.id(jti);
        }
        if (authTime != null) {
            builder.claim("auth_time", authTime);
        }
        return builder.signWith(Keys.hmacShaKeyFor(SECRET.getBytes())).compact();
    }

    private void assertRejected(String token, ErrorCode expected) {
        assertThatThrownBy(() -> service.refresh(token))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(expected);
    }

    private User buildUser() {
        return User.builder()
                .id(UUID.randomUUID())
                .email("user@example.com")
                .password("encoded")
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .build();
    }

    /** Clock whose current instant can be moved by the test. */
    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void set(Instant value) {
            this.now = value;
        }

        void advance(Duration duration) {
            this.now = now.plus(duration);
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
