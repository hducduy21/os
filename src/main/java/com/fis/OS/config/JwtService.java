package com.fis.OS.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

/**
 * Service responsible for JWT creation and verification.
 * <p>
 * Rule (US-3, SD-epic-1 §2): {@link #parse(String)} is the only place that parses a token.
 * Every issued token carries a {@code type} claim ({@link TokenType}) and a unique {@code jti}.
 *
 * @author Claude Code
 */
@Service
@Slf4j
public class JwtService {

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    @Value("${app.jwt.expiration}")
    private long jwtExpiration;

    @Value("${app.jwt.refresh-expiration}")
    private long jwtRefreshExpiration;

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
     * Generates a long-lived refresh token ({@code type=refresh}, random {@code jti}).
     *
     * @param userDetails the authenticated user; its username (email) becomes the subject
     * @return a signed JWT refresh token
     * @author Claude Code
     */
    public String generateRefreshToken(UserDetails userDetails) {
        log.info("generateRefreshToken - start");
        String token = buildToken(userDetails, TokenType.REFRESH, jwtRefreshExpiration);
        log.info("generateRefreshToken - end");
        return token;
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
        long now = System.currentTimeMillis();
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
