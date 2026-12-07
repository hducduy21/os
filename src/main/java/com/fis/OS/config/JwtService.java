package com.fis.OS.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

/**
 * Service responsible for JWT creation and verification.
 * <p>
 * Rule (US-3, SD-epic-1 §2): {@link #parse(String)} is the only place that parses a token.
 * Every issued token carries a {@code type} claim ({@link TokenType}) and a unique {@code jti}.
 * Refresh tokens also carry {@code auth_time} (epoch seconds of the original sign-in) and their
 * {@code exp} never exceeds {@code auth_time + app.jwt.max-session} (US-5, absolute session cap).
 *
 * @author Claude Code
 */
@Service
@Slf4j
public class JwtService {

    /** Claim holding the epoch second of the original sign-in, carried unchanged across refreshes. */
    public static final String AUTH_TIME_CLAIM = "auth_time";

    /** Minimum length of {@code app.jwt.secret} ({@code JWT_SECRET}); 64 chars keep HS512 with raw-byte keys (US-8). */
    public static final int MIN_SECRET_LENGTH = 64;

    /** Startup failure message when the secret is missing or too short (US-8). */
    public static final String SECRET_TOO_SHORT_MESSAGE = "JWT_SECRET must be at least 64 characters";

    private final Clock clock;

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    @Value("${app.jwt.expiration}")
    private long jwtExpiration;

    @Value("${app.jwt.refresh-expiration}")
    private long jwtRefreshExpiration;

    /** Absolute session lifetime counted from {@code auth_time}; default 30 days. */
    @Value("${app.jwt.max-session:P30D}")
    private Duration maxSession = Duration.ofDays(30);

    /**
     * Creates the service with the system UTC clock (used by plain unit tests).
     *
     * @author Claude Code
     */
    public JwtService() {
        this(Clock.systemUTC());
    }

    /**
     * Creates the service with the given clock; used for {@code iat}, {@code exp} and expiry checks.
     *
     * @param clock the clock to read "now" from
     * @author Claude Code
     */
    @Autowired
    public JwtService(Clock clock) {
        this.clock = clock;
    }

    /**
     * Fails application startup when {@code app.jwt.secret} ({@code JWT_SECRET}) is null, blank or
     * shorter than {@value #MIN_SECRET_LENGTH} characters (US-8, SD-epic-1 §3). The secret value is never logged.
     *
     * @throws IllegalStateException with {@link #SECRET_TOO_SHORT_MESSAGE} when the secret is invalid
     * @author Claude Code
     */
    @PostConstruct
    public void validateSecret() {
        log.info("validateSecret - start");
        if (jwtSecret == null || jwtSecret.isBlank() || jwtSecret.length() < MIN_SECRET_LENGTH) {
            log.error("validateSecret - JWT secret missing or shorter than {} characters", MIN_SECRET_LENGTH);
            throw new IllegalStateException(SECRET_TOO_SHORT_MESSAGE);
        }
        log.info("validateSecret - end");
    }

    /**
     * Generates a short-lived access token ({@code type=access}, random {@code jti}).
     *
     * @param userDetails the authenticated user; its username (email) becomes the subject
     * @return a signed JWT access token
     * @author Claude Code
     */
    public String generateAccessToken(UserDetails userDetails) {
        log.info("generateAccessToken - start");
        String token = buildToken(userDetails, TokenType.ACCESS, jwtExpiration);
        log.info("generateAccessToken - end");
        return token;
    }

    /**
     * Generates a refresh token for a new session ({@code auth_time = now}).
     *
     * @param userDetails the authenticated user; its username (email) becomes the subject
     * @return a signed JWT refresh token
     * @author Claude Code
     */
    public String generateRefreshToken(UserDetails userDetails) {
        return generateRefreshToken(userDetails, clock.instant());
    }

    /**
     * Generates a refresh token ({@code type=refresh}, random {@code jti}) for the session that
     * started at {@code authTime}. {@code exp = min(now + refresh-expiration, authTime + max-session)}.
     *
     * @param userDetails the authenticated user; its username (email) becomes the subject
     * @param authTime    the time of the original sign-in (truncated to epoch seconds in the claim)
     * @return a signed JWT refresh token
     * @author Claude Code
     */
    public String generateRefreshToken(UserDetails userDetails, Instant authTime) {
        log.info("generateRefreshToken - start");
        long authTimeSeconds = authTime.getEpochSecond();
        Instant now = clock.instant();
        Instant byLifetime = now.plusMillis(jwtRefreshExpiration);
        Instant byCap = sessionDeadline(Instant.ofEpochSecond(authTimeSeconds));
        Instant expiry = byLifetime.isBefore(byCap) ? byLifetime : byCap;
        String token = Jwts.builder()
                .claim(TokenType.CLAIM, TokenType.REFRESH.claimValue())
                .claim(AUTH_TIME_CLAIM, authTimeSeconds)
                .id(UUID.randomUUID().toString())
                .subject(userDetails.getUsername())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(getSigningKey())
                .compact();
        log.info("generateRefreshToken - end");
        return token;
    }

    /**
     * Returns the absolute end of a session: {@code authTime + app.jwt.max-session}.
     *
     * @param authTime the time of the original sign-in
     * @return the instant from which the session can no longer be refreshed
     * @author Claude Code
     */
    public Instant sessionDeadline(Instant authTime) {
        return authTime.plus(maxSession);
    }

    /**
     * Reads {@code auth_time} (epoch seconds) from already verified claims.
     *
     * @param claims claims returned by {@link #parse(String)}
     * @return the sign-in instant, or empty for legacy tokens without a numeric {@code auth_time}
     * @author Claude Code
     */
    public Optional<Instant> authTimeOf(Claims claims) {
        Object raw = claims.get(AUTH_TIME_CLAIM);
        return raw instanceof Number seconds ? Optional.of(Instant.ofEpochSecond(seconds.longValue())) : Optional.empty();
    }

    /**
     * Verifies the token signature and expiry and returns its claims. Call once per token.
     *
     * @param token the compact JWT (without the {@code Bearer } prefix)
     * @return the verified claims
     * @throws io.jsonwebtoken.ExpiredJwtException when the token is expired
     * @throws JwtException                       when the token is malformed, unsigned or tampered
     * @throws IllegalArgumentException           when the token is null or blank
     * @author Claude Code
     */
    public Claims parse(String token) {
        return Jwts.parser()
                .verifyWith(getSigningKey())
                .clock(() -> Date.from(clock.instant()))
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    /**
     * Reads the {@link TokenType} from already verified claims.
     *
     * @param claims claims returned by {@link #parse(String)}
     * @return the token type, or empty for legacy tokens without {@code type} or unknown values
     * @author Claude Code
     */
    public Optional<TokenType> tokenTypeOf(Claims claims) {
        Object raw = claims.get(TokenType.CLAIM);
        return raw instanceof String value ? TokenType.fromClaim(value) : Optional.empty();
    }

    private String buildToken(UserDetails userDetails, TokenType type, long lifetimeMillis) {
        long now = clock.millis();
        return Jwts.builder()
                .claim(TokenType.CLAIM, type.claimValue())
                .id(UUID.randomUUID().toString())
                .subject(userDetails.getUsername())
                .issuedAt(new Date(now))
                .expiration(new Date(now + lifetimeMillis))
                .signWith(getSigningKey())
                .compact();
    }

    private SecretKey getSigningKey() {
        byte[] keyBytes = jwtSecret.getBytes();
        return Keys.hmacShaKeyFor(keyBytes);
    }
}
