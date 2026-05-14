package com.fis.OS.service.impl;

import com.fis.OS.entity.RefreshToken;
import com.fis.OS.entity.User;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.RefreshTokenRepository;
import com.fis.OS.service.RefreshTokenService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Manages the lifecycle of persisted refresh tokens.
 *
 * @author Claude Code
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RefreshTokenServiceImpl implements RefreshTokenService {

    @Value("${app.jwt.refresh-expiration}")
    private long refreshExpiration;

    private final RefreshTokenRepository refreshTokenRepository;

    /**
     * Creates a refresh token for the user, first deleting any existing token to enforce
     * one active session per user.
     *
     * @param user the user to issue a token for
     * @return the persisted refresh token
     */
    @Override
    @Transactional
    public RefreshToken createRefreshToken(User user) {
        log.info("createRefreshToken - start");
        refreshTokenRepository.deleteByUser(user);

        RefreshToken refreshToken = RefreshToken.builder()
                .token(UUID.randomUUID().toString())
                .user(user)
                .expiryDate(LocalDateTime.now().plus(Duration.ofMillis(refreshExpiration)))
                .build();

        RefreshToken saved = refreshTokenRepository.save(refreshToken);
        log.info("createRefreshToken - end");
        return saved;
    }

    /**
     * Verifies the token is not expired. Deletes it and throws if it is.
     *
     * @param token the refresh token to verify
     * @return the same token when valid
     */
    @Override
    @Transactional
    public RefreshToken verifyExpiration(RefreshToken token) {
        log.info("verifyExpiration - start");
        if (token.isExpired()) {
            refreshTokenRepository.delete(token);
            throw new AppException(ErrorCode.REFRESH_TOKEN_EXPIRED);
        }
        log.info("verifyExpiration - end");
        return token;
    }

    /**
     * Looks up a refresh token by its string value.
     *
     * @param token the token string to search for
     * @return an Optional containing the token if found
     */
    @Override
    public Optional<RefreshToken> findByToken(String token) {
        return refreshTokenRepository.findByToken(token);
    }

    /**
     * Deletes all refresh tokens for the given user.
     *
     * @param user the user whose tokens should be deleted
     */
    @Override
    @Transactional
    public void deleteByUser(User user) {
        log.info("deleteByUser - start");
        refreshTokenRepository.deleteByUser(user);
        log.info("deleteByUser - end");
    }
}
