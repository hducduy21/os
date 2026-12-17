package com.orivo.OS.config;

import com.orivo.OS.entity.User;
import com.orivo.OS.exception.InvalidTokenException;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.UserStatusPolicy;
import com.orivo.OS.exception.AppException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.MessagingException;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

/**
 * Shared access-token pipeline (SD-epic-1 §2) used by the HTTP filter and the STOMP CONNECT
 * interceptor: parse once, require {@code type=access}, load the user by subject (the only query),
 * then check the account status with {@link UserStatusPolicy} on the already-loaded user (US-4).
 * <p>
 * STOMP (US-6): CONNECT stores the token expiry and user id in the WebSocket session attributes
 * ({@link #storeSession}); every SEND / SUBSCRIBE frame calls {@link #revalidate}, which rejects an
 * expired session ({@code TOKEN_EXPIRED}) and re-checks the account status on a fresh copy of the
 * user (one primary-key query per frame).
 *
 * @author Claude Code
 */
@Component
@Slf4j
public class AccessTokenAuthenticator {

    /** STOMP ERROR frame message when the CONNECT token of the session has expired (US-6). */
    public static final String TOKEN_EXPIRED = "TOKEN_EXPIRED";
    /** STOMP ERROR frame message when the session carries no (valid) authentication data. */
    public static final String UNAUTHORIZED = "UNAUTHORIZED";
    /** Session attribute holding the authenticated user id ({@link UUID}). */
    public static final String SESSION_USER_ID = "auth.userId";
    /** Session attribute holding the CONNECT access-token expiry ({@link Instant}). */
    public static final String SESSION_EXPIRES_AT = "auth.expiresAt";

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final UserStatusPolicy userStatusPolicy;
    private final Clock clock;

    /**
     * Creates the authenticator with the application clock (used for STOMP session expiry).
     *
     * @param jwtService       token parser
     * @param userRepository   user lookup
     * @param userStatusPolicy account status rule
     * @param clock            clock for the session expiry check
     * @author Claude Code
     */
    @Autowired
    public AccessTokenAuthenticator(JwtService jwtService, UserRepository userRepository,
                                    UserStatusPolicy userStatusPolicy, Clock clock) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
        this.userStatusPolicy = userStatusPolicy;
        this.clock = clock;
    }

    /**
     * Creates the authenticator with the system UTC clock (kept for callers built without Spring).
     *
     * @param jwtService       token parser
     * @param userRepository   user lookup
     * @param userStatusPolicy account status rule
     * @author Claude Code
     */
    public AccessTokenAuthenticator(JwtService jwtService, UserRepository userRepository,
                                    UserStatusPolicy userStatusPolicy) {
        this(jwtService, userRepository, userStatusPolicy, Clock.systemUTC());
    }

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
     * @throws AppException          {@code ACCOUNT_BANNED} / {@code ACCOUNT_DISABLED} (403) when the
     *                               token is valid but the account is not active (admins included)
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
        userStatusPolicy.check(user);
        log.info("authenticate - end (userId={})", user.getId());
        return new AuthenticatedPrincipal(user, expiration.toInstant());
    }

    /**
     * Stores the user id and token expiry of a successful STOMP CONNECT in the session attributes
     * so that later frames can be re-validated by {@link #revalidate}.
     *
     * @param sessionAttributes the mutable WebSocket session attributes
     * @param principal         the result of {@link #authenticate}
     * @throws MessagingException {@code UNAUTHORIZED} when the session has no attribute map
     * @author Claude Code
     */
    public static void storeSession(Map<String, Object> sessionAttributes, AuthenticatedPrincipal principal) {
        if (sessionAttributes == null) {
            throw new MessagingException(UNAUTHORIZED);
        }
        sessionAttributes.put(SESSION_USER_ID, principal.user().getId());
        sessionAttributes.put(SESSION_EXPIRES_AT, principal.expiresAt());
    }

    /**
     * Re-validates an established STOMP session on SEND / SUBSCRIBE (US-6): the CONNECT token must
     * not have expired ({@code now > exp} -> {@code TOKEN_EXPIRED}), the user is re-loaded by id
     * (one primary-key query) and its status re-checked with {@link UserStatusPolicy}.
     *
     * @param sessionAttributes the WebSocket session attributes written by {@link #storeSession}
     * @return the freshly loaded, active user
     * @throws MessagingException whose message is the code: {@code UNAUTHORIZED} (missing or
     *                            malformed attributes, user no longer exists), {@code TOKEN_EXPIRED},
     *                            {@code ACCOUNT_BANNED} or {@code ACCOUNT_DISABLED}
     * @author Claude Code
     */
    public User revalidate(Map<String, Object> sessionAttributes) {
        log.debug("revalidate - start");
        Object userId = sessionAttributes == null ? null : sessionAttributes.get(SESSION_USER_ID);
        Object expiresAt = sessionAttributes == null ? null : sessionAttributes.get(SESSION_EXPIRES_AT);
        if (!(userId instanceof UUID id) || !(expiresAt instanceof Instant exp)) {
            log.warn("revalidate - rejected: {}", UNAUTHORIZED);
            throw new MessagingException(UNAUTHORIZED);
        }
        if (clock.instant().isAfter(exp)) {
            log.warn("revalidate - rejected: {} (userId={})", TOKEN_EXPIRED, id);
            throw new MessagingException(TOKEN_EXPIRED);
        }
        User user = userRepository.findById(id).orElseThrow(() -> {
            log.warn("revalidate - rejected: {} (unknown userId={})", UNAUTHORIZED, id);
            return new MessagingException(UNAUTHORIZED);
        });
        try {
            userStatusPolicy.check(user);
        } catch (AppException e) {
            log.warn("revalidate - rejected: {} (userId={})", e.getErrorCode(), id);
            throw new MessagingException(e.getErrorCode().name());
        }
        log.debug("revalidate - end (userId={})", id);
        return user;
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
}
