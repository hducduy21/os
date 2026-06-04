package com.fis.OS.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Service responsible for JWT creation and validation.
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
     * Generates a JWT token for the given user with no extra claims.
     *
     * @param userDetails the authenticated user
     * @return a signed JWT string
     */
    public String generateToken(UserDetails userDetails) {
        log.info("generateToken - start");
        String token = generateToken(new HashMap<>(), userDetails);
        log.info("generateToken - end");
        return token;
    }

    /**
     * Generates a JWT token for the given user with additional claims.
     *
     * @param extraClaims additional claims to embed in the token
     * @param userDetails the authenticated user
     * @return a signed JWT string
     */
    public String generateToken(Map<String, Object> extraClaims, UserDetails userDetails) {
        log.info("generateToken with claims - start");
        String token = Jwts.builder()
                .claims(extraClaims)
                .subject(userDetails.getUsername())
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + jwtExpiration))
                .signWith(getSigningKey())
                .compact();
        log.info("generateToken with claims - end");
        return token;
    }

    /**
     * Generates a JWT refresh token for the given user with a {@code type: "refresh"} claim.
     *
     * @param userDetails the authenticated user
     * @return a signed JWT refresh token string
     */
    public String generateRefreshToken(UserDetails userDetails) {
        log.info("generateRefreshToken - start");
        Map<String, Object> claims = new HashMap<>();
        claims.put("type", "refresh");
        String token = Jwts.builder()
                .claims(claims)
                .subject(userDetails.getUsername())
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + jwtRefreshExpiration))
                .signWith(getSigningKey())
                .compact();
        log.info("generateRefreshToken - end");
        return token;
    }

    /**
     * Returns true if the token carries the {@code type: "refresh"} claim.
     *
     * @param token the JWT to inspect
     * @return true when the token is a refresh token
     */
    public boolean isRefreshToken(String token) {
        return "refresh".equals(extractClaim(token, claims -> claims.get("type", String.class)));
    }

    /**
     * Validates that the token belongs to the given user and has not expired.
     *
     * @param token       the JWT to validate
     * @param userDetails the user to validate against
     * @return true if the token is valid
     */
    public boolean isTokenValid(String token, UserDetails userDetails) {
        log.info("isTokenValid - start");
        final String username = extractUsername(token);
        boolean valid = username.equals(userDetails.getUsername()) && !isTokenExpired(token);
        log.info("isTokenValid - end");
        return valid;
    }

    /**
     * Extracts the username (subject) from a JWT token.
     *
     * @param token the JWT to parse
     * @return the subject claim value
     */
    public String extractUsername(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    private boolean isTokenExpired(String token) {
        return extractExpiration(token).before(new Date());
    }

    private Date extractExpiration(String token) {
        return extractClaim(token, Claims::getExpiration);
    }

    private <T> T extractClaim(String token, Function<Claims, T> claimsResolver) {
        final Claims claims = extractAllClaims(token);
        return claimsResolver.apply(claims);
    }

    private Claims extractAllClaims(String token) {
        return Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    private SecretKey getSigningKey() {
        byte[] keyBytes = jwtSecret.getBytes();
        return Keys.hmacShaKeyFor(keyBytes);
    }
}
