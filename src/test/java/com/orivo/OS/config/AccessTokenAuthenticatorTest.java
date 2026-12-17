package com.orivo.OS.config;

import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.InvalidTokenException;
import com.orivo.OS.repository.UserRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link AccessTokenAuthenticator} using a real {@link JwtService}.
 *
 * @author Claude Code
 */
class AccessTokenAuthenticatorTest {

    private static final String SECRET = "unit-test-only-dummy-jwt-secret-not-for-real-use-0123456789-abcdefghijklmnopqrstuvwxyz";

    private JwtService jwtService;
    private UserRepository userRepository;
    private AccessTokenAuthenticator authenticator;
    private User user;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService();
        ReflectionTestUtils.setField(jwtService, "jwtSecret", SECRET);
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", 900_000L);
        ReflectionTestUtils.setField(jwtService, "jwtRefreshExpiration", 604_800_000L);
        userRepository = mock(UserRepository.class);
        authenticator = new AccessTokenAuthenticator(jwtService, userRepository, new com.orivo.OS.service.UserStatusPolicy());
        user = User.builder().id(UUID.randomUUID()).email("alice@example.com").password("x")
                .fullName("Alice").role(Role.CUSTOMER).status(UserStatus.ACTIVE).build();
    }

    @Test
    void authenticate_accessToken_returnsUserAndExpiry() {
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        String token = jwtService.generateAccessToken(user);

        AuthenticatedPrincipal principal = authenticator.authenticate(token);

        assertThat(principal.user()).isSameAs(user);
        assertThat(principal.expiresAt()).isEqualTo(jwtService.parse(token).getExpiration().toInstant());
        verify(userRepository, times(1)).findByEmail("alice@example.com");
        verifyNoMoreInteractions(userRepository);
    }

    @Test
    void authenticate_refreshToken_rejectedWithoutQuery() {
        String token = jwtService.generateRefreshToken(user);

        assertThatThrownBy(() -> authenticator.authenticate(token))
                .isInstanceOf(InvalidTokenException.class).hasMessage("not an access token");
        verifyNoInteractions(userRepository);
    }

    @Test
    void authenticate_untypedLegacyToken_rejected() {
        String legacy = Jwts.builder().subject("alice@example.com")
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes())).compact();

        assertThatThrownBy(() -> authenticator.authenticate(legacy))
                .isInstanceOf(InvalidTokenException.class);
        verifyNoInteractions(userRepository);
    }

    @Test
    void authenticate_expiredToken_rejected() {
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", -1_000L);
        String token = jwtService.generateAccessToken(user);

        assertThatThrownBy(() -> authenticator.authenticate(token))
                .isInstanceOf(InvalidTokenException.class).hasMessage("expired");
        verifyNoInteractions(userRepository);
    }

    @Test
    void authenticate_tamperedToken_rejected() {
        String token = jwtService.generateAccessToken(user);
        String tampered = token.substring(0, token.length() - 3) + (token.endsWith("AAA") ? "BBB" : "AAA");

        assertThatThrownBy(() -> authenticator.authenticate(tampered))
                .isInstanceOf(InvalidTokenException.class);
        verifyNoInteractions(userRepository);
    }

    @Test
    void authenticate_nullOrBlankToken_rejected() {
        assertThatThrownBy(() -> authenticator.authenticate(null)).isInstanceOf(InvalidTokenException.class);
        assertThatThrownBy(() -> authenticator.authenticate("  ")).isInstanceOf(InvalidTokenException.class);
    }

    @Test
    void authenticate_unknownSubject_rejected() {
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.empty());
        String token = jwtService.generateAccessToken(user);

        assertThatThrownBy(() -> authenticator.authenticate(token))
                .isInstanceOf(InvalidTokenException.class).hasMessage("unknown subject");
    }

    @Test
    void authenticate_missingExpiry_rejected() {
        String noExp = Jwts.builder().subject("alice@example.com").claim("type", "access")
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes())).compact();

        assertThatThrownBy(() -> authenticator.authenticate(noExp))
                .isInstanceOf(InvalidTokenException.class).hasMessage("missing subject or expiry");
    }

    @Test
    void bearerTokenOf_extractsOrReturnsNull() {
        assertThat(AccessTokenAuthenticator.bearerTokenOf("Bearer abc.def")).isEqualTo("abc.def");
        assertThat(AccessTokenAuthenticator.bearerTokenOf("Bearer   abc ")).isEqualTo("abc");
        assertThat(AccessTokenAuthenticator.bearerTokenOf("Bearer ")).isNull();
        assertThat(AccessTokenAuthenticator.bearerTokenOf("Basic abc")).isNull();
        assertThat(AccessTokenAuthenticator.bearerTokenOf("bearer abc")).isNull();
        assertThat(AccessTokenAuthenticator.bearerTokenOf(null)).isNull();
    }

    @Test
    void principal_requiresUserAndExpiry() {
        assertThatThrownBy(() -> new AuthenticatedPrincipal(null, java.time.Instant.now()))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new AuthenticatedPrincipal(user, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void authenticate_bannedOrInactiveUser_throwsStatusErrorAfterSingleLookup() {
        Object[][] cases = {
                {UserStatus.BANNED, ErrorCode.ACCOUNT_BANNED},
                {UserStatus.INACTIVE, ErrorCode.ACCOUNT_DISABLED},
                {null, ErrorCode.ACCOUNT_DISABLED}};
        for (Object[] c : cases) {
            reset(userRepository);
            user.setStatus((UserStatus) c[0]);
            when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
            String token = jwtService.generateAccessToken(user);

            assertThatThrownBy(() -> authenticator.authenticate(token))
                    .isInstanceOf(AppException.class)
                    .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(c[1]));
            verify(userRepository, times(1)).findByEmail("alice@example.com");
            verifyNoMoreInteractions(userRepository);
        }
    }

    @Test
    void authenticate_bannedAdmin_isRejected() {
        user.setRole(Role.ADMIN);
        user.setStatus(UserStatus.BANNED);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        String token = jwtService.generateAccessToken(user);

        assertThatThrownBy(() -> authenticator.authenticate(token))
                .isInstanceOf(AppException.class)
                .satisfies(e -> assertThat(((AppException) e).getErrorCode()).isEqualTo(ErrorCode.ACCOUNT_BANNED));
    }

    // ---- US-6: STOMP session store / revalidate ----

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

    private AccessTokenAuthenticator withClock(Instant now) {
        return new AccessTokenAuthenticator(jwtService, userRepository,
                new com.orivo.OS.service.UserStatusPolicy(), Clock.fixed(now, ZoneOffset.UTC));
    }

    private Map<String, Object> session(Instant exp) {
        Map<String, Object> attrs = new HashMap<>();
        attrs.put(AccessTokenAuthenticator.SESSION_USER_ID, user.getId());
        attrs.put(AccessTokenAuthenticator.SESSION_EXPIRES_AT, exp);
        return attrs;
    }

    @Test
    void storeSession_putsUserIdAndExpiry() {
        Map<String, Object> attrs = new HashMap<>();

        AccessTokenAuthenticator.storeSession(attrs, new AuthenticatedPrincipal(user, NOW));

        assertThat(attrs).containsEntry(AccessTokenAuthenticator.SESSION_USER_ID, user.getId())
                .containsEntry(AccessTokenAuthenticator.SESSION_EXPIRES_AT, NOW);
    }

    @Test
    void storeSession_nullAttributes_unauthorized() {
        assertThatThrownBy(() -> AccessTokenAuthenticator.storeSession(null, new AuthenticatedPrincipal(user, NOW)))
                .isInstanceOf(org.springframework.messaging.MessagingException.class).hasMessage("UNAUTHORIZED");
    }

    @Test
    void revalidate_validSession_returnsUserWithSingleFindById() {
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));

        User result = withClock(NOW).revalidate(session(NOW.plusSeconds(60)));

        assertThat(result).isSameAs(user);
        verify(userRepository, times(1)).findById(user.getId());
        verifyNoMoreInteractions(userRepository);
    }

    @Test
    void revalidate_nowEqualsExp_stillValid() {
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));

        assertThat(withClock(NOW).revalidate(session(NOW))).isSameAs(user);
    }

    @Test
    void revalidate_nowAfterExp_tokenExpiredWithoutQuery() {
        assertThatThrownBy(() -> withClock(NOW.plusMillis(1)).revalidate(session(NOW)))
                .isInstanceOf(org.springframework.messaging.MessagingException.class).hasMessage("TOKEN_EXPIRED");
        verifyNoInteractions(userRepository);
    }

    @Test
    void revalidate_bannedOrInactiveUser_throwsStatusCode() {
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        user.setStatus(UserStatus.BANNED);
        assertThatThrownBy(() -> withClock(NOW).revalidate(session(NOW.plusSeconds(60))))
                .isInstanceOf(org.springframework.messaging.MessagingException.class).hasMessage("ACCOUNT_BANNED");

        user.setStatus(UserStatus.INACTIVE);
        assertThatThrownBy(() -> withClock(NOW).revalidate(session(NOW.plusSeconds(60))))
                .isInstanceOf(org.springframework.messaging.MessagingException.class).hasMessage("ACCOUNT_DISABLED");
    }

    @Test
    void revalidate_missingOrMalformedAttributes_unauthorizedWithoutQuery() {
        Map<String, Object> noExp = new HashMap<>();
        noExp.put(AccessTokenAuthenticator.SESSION_USER_ID, user.getId());
        Map<String, Object> noUser = new HashMap<>();
        noUser.put(AccessTokenAuthenticator.SESSION_EXPIRES_AT, NOW.plusSeconds(60));
        Map<String, Object> wrongTypes = new HashMap<>();
        wrongTypes.put(AccessTokenAuthenticator.SESSION_USER_ID, "not-a-uuid");
        wrongTypes.put(AccessTokenAuthenticator.SESSION_EXPIRES_AT, "soon");

        for (Map<String, Object> attrs : java.util.Arrays.<Map<String, Object>>asList(null, new HashMap<String, Object>(), noExp, noUser, wrongTypes)) {
            assertThatThrownBy(() -> withClock(NOW).revalidate(attrs))
                    .isInstanceOf(org.springframework.messaging.MessagingException.class).hasMessage("UNAUTHORIZED");
        }
        verifyNoInteractions(userRepository);
    }

    @Test
    void revalidate_deletedUser_unauthorized() {
        when(userRepository.findById(user.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> withClock(NOW).revalidate(session(NOW.plusSeconds(60))))
                .isInstanceOf(org.springframework.messaging.MessagingException.class).hasMessage("UNAUTHORIZED");
    }
}
