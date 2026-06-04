package com.fis.OS.service.impl;

import com.fis.OS.config.JwtService;
import com.fis.OS.entity.User;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.UserRepository;
import com.fis.OS.service.RefreshTokenService;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Manages stateless JWT refresh token lifecycle. Tokens are signed JWTs — nothing is persisted.
 *
 * @author Claude Code
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RefreshTokenServiceImpl implements RefreshTokenService {

    private final JwtService jwtService;
    private final UserRepository userRepository;

    /**
     * Generates a JWT refresh token for the given user.
     *
     * @param user the user to issue a token for
     * @return a signed JWT refresh token string
     */
    @Override
    public String createRefreshToken(User user) {
        log.info("createRefreshToken - start");
        String token = jwtService.generateRefreshToken(user);
        log.info("createRefreshToken - end");
        return token;
    }

    /**
     * Validates the refresh token's signature, expiry, and type claim, then returns the owning user.
     *
     * @param token the JWT refresh token string
     * @return the user identified by the token
     */
    @Override
    public User validateRefreshToken(String token) {
        log.info("validateRefreshToken - start");
        try {
            if (!jwtService.isRefreshToken(token)) {
                throw new AppException(ErrorCode.INVALID_TOKEN);
            }
            String email = jwtService.extractUsername(token);
            User user = userRepository.findByEmail(email)
                    .orElseThrow(() -> new AppException(ErrorCode.REFRESH_TOKEN_NOT_FOUND));
            log.info("validateRefreshToken - end");
            return user;
        } catch (AppException e) {
            throw e;
        } catch (ExpiredJwtException e) {
            throw new AppException(ErrorCode.REFRESH_TOKEN_EXPIRED);
        } catch (JwtException e) {
            throw new AppException(ErrorCode.INVALID_TOKEN);
        }
    }
}
