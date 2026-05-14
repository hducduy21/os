package com.fis.OS.repository;

import com.fis.OS.entity.RefreshToken;
import com.fis.OS.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;

import java.util.Optional;

/**
 * Repository for {@link RefreshToken} persistence operations.
 *
 * @author Claude Code
 */
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    /**
     * Finds a refresh token by its token string.
     *
     * @param token the token string
     * @return an Optional containing the token if found
     */
    Optional<RefreshToken> findByToken(String token);

    /**
     * Deletes all refresh tokens belonging to the given user.
     *
     * @param user the user whose tokens should be removed
     */
    @Modifying
    void deleteByUser(User user);
}
