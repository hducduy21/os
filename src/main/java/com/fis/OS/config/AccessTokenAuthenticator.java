package com.fis.OS.config;

import com.fis.OS.entity.User;
import com.fis.OS.exception.InvalidTokenException;
import com.fis.OS.repository.UserRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Date;

/**
 * Shared access-token pipeline (SD-epic-1 §2) used by the HTTP filter and the STOMP CONNECT
 * interceptor: parse once, require {@code type=access}, load the user by subject (the only query).
 * <p>
 * Extension points: US-4 adds the user status check in {@link #checkUser(User)};
 * US-6 adds {@code revalidate(...)} for STOMP SEND/SUBSCRIBE.
 *
 * @author Claude Code
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AccessTokenAuthenticator {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final UserRepository userRepository;

    /**
     * Extracts the compact token from an {@code Authorization} header value.
     *
     * @param authorizationHeader the raw header value, may be null
     * @return the token after {@code "Bearer "}, or null when the header is absent, not a bearer
     *         header or has an empty token
     * @author Claude Code
     */
    public static String bearerTokenOf(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith(BEARER_PREFIX)) {
            return null;
        }
        String token = authorizationHeader.substring(BEARER_PREFIX.length()).trim();
        return token.isEmpty() ? null : token;
    }

    /**
     * Authenticates an access token.
     *
     * @param token the compact JWT (without {@code "Bearer "})
     * @return the loaded user and the token expiry
     * @throws InvalidTokenException when the token is missing, malformed, tampered, expired,
     *                               not an access token (refresh or legacy untyped) or its
     *                               subject is unknown
     * @author Claude Code
     */
    public AuthenticatedPrincipal authenticate(String token) {
        log.info("authenticate - start");
        Claims claims = parse(token);
        if (jwtService.tokenTypeOf(claims).filter(TokenType.ACCESS::equals).isEmpty()) {
            throw new InvalidTokenException("not an access token");
        }
        String email = claims.getSubject();
        Date expiration = claims.getExpiration();
        if (email == null || email.isBlank() || expiration == null) {
            throw new InvalidTokenException("missing subject or expiry");
        }
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new InvalidTokenException("unknown subject"));
        checkUser(user);
        log.info("authenticate - end (userId={})", user.getId());
        return new AuthenticatedPrincipal(user, expiration.toInstant());
    }

    private Claims parse(String token) {
        if (token == null || token.isBlank()) {
            throw new InvalidTokenException("missing token");
        }
        try {
            return jwtService.parse(token);
        } catch (ExpiredJwtException e) {
            throw new InvalidTokenException("expired");
        } catch (JwtException | IllegalArgumentException e) {
            throw new InvalidTokenException("invalid (" + e.getClass().getSimpleName() + ")");
        }
    }

    /**
     * Checks on the already-loaded user, without another query.
     * US-4 extension point: call {@code UserStatusPolicy.check(user)} here
     * (BANNED -> ACCOUNT_BANNED, not ACTIVE -> ACCOUNT_DISABLED).
     *
     * @param user the user identified by the token
     */
    private void checkUser(User user) {
        // No user checks yet (status enforcement is US-4).
    }
}
