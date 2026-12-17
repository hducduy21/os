package com.orivo.OS.config;

import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Date;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link JwtService} (US-3): typed tokens, jti, single parse.
 *
 * @author Claude Code
 */
class JwtServiceTest {

    private static final String SECRET = "unit-test-only-dummy-jwt-secret-not-for-real-use-0123456789-abcdefghijklmnopqrstuvwxyz";
    private static final long ACCESS_MS = 900_000L;
    private static final long REFRESH_MS = 604_800_000L;

    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService();
        ReflectionTestUtils.setField(jwtService, "jwtSecret", SECRET);
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", ACCESS_MS);
        ReflectionTestUtils.setField(jwtService, "jwtRefreshExpiration", REFRESH_MS);
    }

    @Test
    void generateAccessToken_hasThreePartsAndTypeAccess() {
        String token = jwtService.generateAccessToken(buildUser("alice@example.com"));

        assertThat(token.split("\\.")).hasSize(3);
        Claims claims = jwtService.parse(token);
        assertThat(claims.getSubject()).isEqualTo("alice@example.com");
        assertThat(jwtService.tokenTypeOf(claims)).contains(TokenType.ACCESS);
        assertThat(claims.getId()).isNotBlank();
    }

    @Test
    void generateAccessToken_lifetimeIsAccessExpiration() {
        Claims claims = jwtService.parse(jwtService.generateAccessToken(buildUser("a@example.com")));

        long lifetime = claims.getExpiration().getTime() - claims.getIssuedAt().getTime();
        assertThat(lifetime).isBetween(ACCESS_MS - 1_000, ACCESS_MS + 1_000);
    }

    @Test
    void generateRefreshToken_hasTypeRefreshAndRefreshLifetime() {
        Claims claims = jwtService.parse(jwtService.generateRefreshToken(buildUser("a@example.com")));

        assertThat(jwtService.tokenTypeOf(claims)).contains(TokenType.REFRESH);
        assertThat(claims.getId()).isNotBlank();
        long lifetime = claims.getExpiration().getTime() - claims.getIssuedAt().getTime();
        assertThat(lifetime).isBetween(REFRESH_MS - 1_000, REFRESH_MS + 1_000);
    }

    @Test
    void generateTokens_jtiIsUniquePerToken() {
        User user = buildUser("a@example.com");

        String jti1 = jwtService.parse(jwtService.generateAccessToken(user)).getId();
        String jti2 = jwtService.parse(jwtService.generateAccessToken(user)).getId();
        String jti3 = jwtService.parse(jwtService.generateRefreshToken(user)).getId();

        assertThat(jti1).isNotEqualTo(jti2).isNotEqualTo(jti3);
        assertThat(jti2).isNotEqualTo(jti3);
    }

    @Test
    void parse_expiredToken_throwsExpiredJwtException() {
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", -1_000L);
        String token = jwtService.generateAccessToken(buildUser("eve@example.com"));

        assertThatThrownBy(() -> jwtService.parse(token)).isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void parse_tamperedSignature_throwsJwtException() {
        String token = jwtService.generateAccessToken(buildUser("a@example.com"));
        String tampered = token.substring(0, token.length() - 3)
                + (token.endsWith("AAA") ? "BBB" : "AAA");

        assertThatThrownBy(() -> jwtService.parse(tampered)).isInstanceOf(JwtException.class);
    }

    @Test
    void parse_signedWithOtherKey_throwsJwtException() {
        String foreign = Jwts.builder().subject("a@example.com")
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor("another-secret-another-secret-another-secret-123".getBytes()))
                .compact();

        assertThatThrownBy(() -> jwtService.parse(foreign)).isInstanceOf(JwtException.class);
    }

    @Test
    void parse_garbageOrBlank_throws() {
        assertThatThrownBy(() -> jwtService.parse("not.a.valid.jwt")).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> jwtService.parse("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> jwtService.parse(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void tokenTypeOf_untypedLegacyToken_isEmpty() {
        String legacy = Jwts.builder().subject("a@example.com")
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes()))
                .compact();

        assertThat(jwtService.tokenTypeOf(jwtService.parse(legacy))).isEqualTo(Optional.empty());
    }

    @Test
    void tokenTypeOf_unknownOrNonStringValue_isEmpty() {
        for (Object value : new Object[]{"ACCESS", "other", 5}) {
            String token = Jwts.builder().subject("a@example.com").claim("type", value)
                    .expiration(new Date(System.currentTimeMillis() + 60_000))
                    .signWith(Keys.hmacShaKeyFor(SECRET.getBytes()))
                    .compact();

            assertThat(jwtService.tokenTypeOf(jwtService.parse(token))).isEmpty();
        }
    }

    @Test
    void generateRefreshToken_carriesJtiAuthTimeAndCappedExp() {
        java.time.Instant t0 = java.time.Instant.parse("2026-01-01T00:00:00Z");
        JwtService svc = new JwtService(java.time.Clock.fixed(t0.plus(java.time.Duration.ofDays(28)), java.time.ZoneOffset.UTC));
        ReflectionTestUtils.setField(svc, "jwtSecret", SECRET);
        ReflectionTestUtils.setField(svc, "jwtExpiration", ACCESS_MS);
        ReflectionTestUtils.setField(svc, "jwtRefreshExpiration", REFRESH_MS);
        ReflectionTestUtils.setField(svc, "maxSession", java.time.Duration.ofDays(30));

        Claims claims = svc.parse(svc.generateRefreshToken(buildUser("a@example.com"), t0));

        assertThat(claims.getId()).isNotBlank();
        assertThat(svc.authTimeOf(claims)).contains(t0);
        assertThat(claims.getExpiration().toInstant()).isEqualTo(t0.plus(java.time.Duration.ofDays(30)));
    }

    @Test
    void generateRefreshToken_earlySession_expIsNowPlusRefreshLifetime() {
        java.time.Instant t0 = java.time.Instant.parse("2026-01-01T00:00:00Z");
        JwtService svc = new JwtService(java.time.Clock.fixed(t0, java.time.ZoneOffset.UTC));
        ReflectionTestUtils.setField(svc, "jwtSecret", SECRET);
        ReflectionTestUtils.setField(svc, "jwtRefreshExpiration", REFRESH_MS);
        ReflectionTestUtils.setField(svc, "maxSession", java.time.Duration.ofDays(30));

        Claims claims = svc.parse(svc.generateRefreshToken(buildUser("a@example.com"), t0));

        assertThat(claims.getExpiration().toInstant()).isEqualTo(t0.plusMillis(REFRESH_MS));
    }

    @Test
    void authTimeOf_missingOrNonNumeric_isEmpty() {
        for (Object value : new Object[]{null, "123"}) {
            var b = Jwts.builder().subject("a@example.com")
                    .expiration(new Date(System.currentTimeMillis() + 60_000));
            if (value != null) {
                b.claim("auth_time", value);
            }
            String token = b.signWith(Keys.hmacShaKeyFor(SECRET.getBytes())).compact();

            assertThat(jwtService.authTimeOf(jwtService.parse(token))).isEmpty();
        }
    }

    private User buildUser(String email) {
        return User.builder()
                .id(UUID.randomUUID())
                .email(email)
                .password("encoded")
                .fullName("Test User")
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .build();
    }

    // ---- US-8: validateSecret (fail-fast on missing / short JWT_SECRET) ----

    private static JwtService serviceWithSecret(String secret) {
        JwtService svc = new JwtService();
        ReflectionTestUtils.setField(svc, "jwtSecret", secret);
        return svc;
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @org.junit.jupiter.params.provider.ValueSource(strings = {"", "   ", "\t\n"})
    void validateSecret_nullOrBlank_throwsWithMessage(String secret) {
        JwtService svc = serviceWithSecret(secret);

        assertThatThrownBy(svc::validateSecret)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(JwtService.SECRET_TOO_SHORT_MESSAGE);
    }

    @Test
    void validateSecret_63Chars_throwsWithoutLeakingSecret() {
        String secret = "s3cr3t-value-".repeat(5).substring(0, 63);
        assertThat(secret).hasSize(63);
        JwtService svc = serviceWithSecret(secret);

        assertThatThrownBy(svc::validateSecret)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(JwtService.SECRET_TOO_SHORT_MESSAGE)
                .satisfies(e -> assertThat(String.valueOf(e.getMessage())).doesNotContain(secret));
    }

    @Test
    void validateSecret_exactly64Chars_ok() {
        String secret = "a".repeat(64);

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(serviceWithSecret(secret)::validateSecret);
    }

    @Test
    void validateSecret_longerThan64Chars_ok() {
        org.junit.jupiter.api.Assertions.assertDoesNotThrow(serviceWithSecret("b".repeat(200))::validateSecret);
    }

    @Test
    void validateSecret_committedDummySecretIsValid() {
        org.junit.jupiter.api.Assertions.assertDoesNotThrow(serviceWithSecret(SECRET)::validateSecret);
        assertThat(SECRET.length()).isGreaterThanOrEqualTo(JwtService.MIN_SECRET_LENGTH);
    }
}
