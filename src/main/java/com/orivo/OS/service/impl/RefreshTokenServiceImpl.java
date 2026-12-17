package com.orivo.OS.service.impl;

import com.orivo.OS.config.JwtService;
import com.orivo.OS.config.TokenType;
import com.orivo.OS.entity.User;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.RefreshTokenService;
import com.orivo.OS.service.UserStatusPolicy;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Stateless refresh token lifecycle (US-5): tokens are signed JWTs, nothing is persisted.
 * <p>
 * Check order on refresh (SD-epic-1 §4.2): parse once (bad signature/malformed -> {@code INVALID_TOKEN},
 * expired -> {@code REFRESH_TOKEN_EXPIRED}) -> {@code type=refresh} -> {@code jti} and {@code auth_time}
 * present (legacy tokens -> {@code INVALID_TOKEN}) -> session cap -> user by {@code sub}
 * ({@code REFRESH_TOKEN_NOT_FOUND}) -> {@link UserStatusPolicy}. Never logs the token itself.
 *
 * @author Claude Code
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RefreshTokenServiceImpl implements RefreshTokenService {

    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final UserStatusPolicy userStatusPolicy;
    private final Clock clock;

    /**
     * Issues a refresh token for a new session ({@code auth_time = now}).
     *
     * @param user the user to issue a token for
     * @return a signed JWT refresh token string
     * @author Claude Code
     */
    @Override
    public String issue(User user) {
        log.info("issue - start");
        String token = jwtService.generateRefreshToken(user, clock.instant());
        log.info("issue - end (userId={})", user.getId());
        return token;
    }

    /**
     * Verifies the refresh token and issues a new access token plus a refresh token carrying the
     * same {@code auth_time}. The presented token is not revoked.
     *
     * @param rawRefreshToken the refresh token posted by the client
     * @return the user and the new token pair
     * @author Claude Code
     */
    @Override
    public RefreshedSession refresh(String rawRefreshToken) {
        log.info("refresh - start");
        VerifiedRefresh verified = verify(rawRefreshToken);
        User user = verified.user();
        String accessToken = jwtService.generateAccessToken(user);
        String refreshToken = jwtService.generateRefreshToken(user, verified.authTime());
        log.info("refresh - end (userId={}, jti={})", user.getId(), verified.jti());
        return new RefreshedSession(user, accessToken, refreshToken);
    }

    /**
     * Runs every refresh check without issuing tokens.
     *
     * @param token the JWT refresh token string
     * @return the user identified by the token
     * @author Claude Code
     */
    @Override
    public User validateRefreshToken(String token) {
        log.info("validateRefreshToken - start");
        VerifiedRefresh verified = verify(token);
        log.info("validateRefreshToken - end (userId={}, jti={})", verified.user().getId(), verified.jti());
        return verified.user();
    }

    private VerifiedRefresh verify(String token) {
        Claims claims = parse(token);
        if (jwtService.tokenTypeOf(claims).filter(TokenType.REFRESH::equals).isEmpty()) {
            throw reject(ErrorCode.INVALID_TOKEN, "not a refresh token");
        }
        String jti = claims.getId();
        Optional<Instant> authTime = jwtService.authTimeOf(claims);
        if (jti == null || jti.isBlank() || authTime.isEmpty()) {
            throw reject(ErrorCode.INVALID_TOKEN, "legacy refresh token without jti/auth_time");
        }
        if (!clock.instant().isBefore(jwtService.sessionDeadline(authTime.get()))) {
            throw reject(ErrorCode.REFRESH_TOKEN_EXPIRED, "session cap reached");
        }
        String email = claims.getSubject();
        if (email == null || email.isBlank()) {
            throw reject(ErrorCode.INVALID_TOKEN, "missing subject");
        }
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> reject(ErrorCode.REFRESH_TOKEN_NOT_FOUND, "user not found"));
        try {
            userStatusPolicy.check(user);
        } catch (AppException e) {
            log.warn("refresh - rejected code={} reason=user status (userId={})", e.getErrorCode(), user.getId());
            throw e;
        }
        return new VerifiedRefresh(user, authTime.get(), jti);
    }

    private Claims parse(String token) {
        if (token == null || token.isBlank()) {
            throw reject(ErrorCode.INVALID_TOKEN, "blank token");
        }
        try {
            return jwtService.parse(token);
        } catch (ExpiredJwtException e) {
            throw reject(ErrorCode.REFRESH_TOKEN_EXPIRED, "jwt expired");
        } catch (JwtException | IllegalArgumentException e) {
            throw reject(ErrorCode.INVALID_TOKEN, "malformed or bad signature");
        }
    }

    private AppException reject(ErrorCode code, String reason) {
        log.warn("refresh - rejected code={} reason={}", code, reason);
        return new AppException(code);
    }

    private record VerifiedRefresh(User user, Instant authTime, String jti) {
    }
}
