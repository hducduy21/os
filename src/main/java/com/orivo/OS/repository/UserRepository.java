package com.orivo.OS.repository;

import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.service.EmailNormalizer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for {@link User} persistence operations.
 *
 * <p>Email lookups are case-insensitive (BUG-063): new rows are stored normalized (trimmed, lower-case,
 * see {@link EmailNormalizer}), legacy mixed-case rows are still found.
 *
 * @author Claude Code
 */
public interface UserRepository extends JpaRepository<User, UUID> {

    /**
     * All users whose email equals the given one ignoring case; an exact (case-sensitive) match first,
     * then oldest first. More than one row only exists for legacy case-variant duplicates.
     *
     * @param email the normalized email
     * @param raw   the email as given (preferred on an exact match)
     * @return the matching users, best match first
     */
    @Query("select u from User u where lower(u.email) = lower(:email) "
            + "order by case when u.email = :raw then 0 else 1 end, u.createdAt asc")
    List<User> findAllByEmailIgnoreCase(@Param("email") String email, @Param("raw") String raw);

    /**
     * Finds a user by email, ignoring case and surrounding whitespace. If legacy case-variant duplicates
     * exist, the exact match (e.g. a JWT subject) wins, otherwise the oldest account.
     *
     * @param email the email to search for
     * @return an Optional containing the user if found
     */
    default Optional<User> findByEmail(String email) {
        if (email == null) {
            return Optional.empty();
        }
        return findAllByEmailIgnoreCase(EmailNormalizer.normalize(email), email.trim())
                .stream().findFirst();
    }

    /**
     * Checks whether a user with the given email (ignoring case) already exists.
     *
     * @param email the email to check
     * @return true if a user with this email exists
     */
    @Query("select count(u) > 0 from User u where lower(u.email) = lower(:email)")
    boolean existsByNormalizedEmail(@Param("email") String email);

    /**
     * Checks whether a user with the given email already exists, ignoring case and surrounding whitespace.
     *
     * @param email the email to check
     * @return true if a user with this email exists
     */
    default boolean existsByEmail(String email) {
        return email != null && existsByNormalizedEmail(EmailNormalizer.normalize(email));
    }

    List<User> findByRole(Role role);

    /**
     * Finds the users with the given role and account status (epic-5: notification recipients are ACTIVE admins).
     *
     * @param role   the role
     * @param status the account status
     * @return the matching users, unordered
     */
    List<User> findByRoleAndStatus(Role role, UserStatus status);
}
