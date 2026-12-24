package com.orivo.OS.repository;

import com.orivo.OS.entity.SigningOtp;
import com.orivo.OS.entity.enums.SigningOtpVoidReason;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for {@link SigningOtp} (US-119). A document is addressed by {@code documentId} = the Change Request id of an
 * appendix, else the project id of the main contract ({@code coalesce(changeRequestId, projectId)}). "Open" = neither
 * consumed nor voided; it says nothing about the expiry.
 *
 * @author Claude Code
 */
public interface SigningOtpRepository extends JpaRepository<SigningOtp, UUID> {

    /**
     * Locks a code by id.
     *
     * @param id the code id
     * @return the locked row
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from SigningOtp o where o.id = :id")
    Optional<SigningOtp> findByIdForUpdate(@Param("id") UUID id);

    /**
     * Locks the open code of a document (at most one, partial unique index).
     *
     * @param documentId the document
     * @param userId     the user the code was issued to
     * @return the locked row; empty when no code is open
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select o from SigningOtp o
            where coalesce(o.changeRequestId, o.projectId) = :documentId and o.userId = :userId
              and o.consumedAt is null and o.voidedAt is null
            """)
    Optional<SigningOtp> findOpenForUpdate(@Param("documentId") UUID documentId, @Param("userId") UUID userId);

    /**
     * Creation times of the codes of a document, newest first, without those whose email could not be sent.
     *
     * @param documentId the document
     * @param userId     the user
     * @param limit      how many
     * @return the creation times
     */
    @Query("""
            select o.createdAt from SigningOtp o
            where coalesce(o.changeRequestId, o.projectId) = :documentId and o.userId = :userId
              and (o.voidReason is null
                   or o.voidReason <> com.orivo.OS.entity.enums.SigningOtpVoidReason.SEND_FAILED)
            order by o.createdAt desc
            """)
    List<LocalDateTime> findCreatedAt(@Param("documentId") UUID documentId, @Param("userId") UUID userId, Limit limit);

    /**
     * Voids the open code of a document, if any.
     *
     * @param documentId the document
     * @param reason     why
     * @param now        the current UTC wall time
     * @return the number of voided rows (0 or 1)
     */
    @Modifying
    @Query("""
            update SigningOtp o set o.voidedAt = :now, o.voidReason = :reason
            where coalesce(o.changeRequestId, o.projectId) = :documentId
              and o.consumedAt is null and o.voidedAt is null
            """)
    int voidOpen(@Param("documentId") UUID documentId, @Param("reason") SigningOtpVoidReason reason,
                 @Param("now") LocalDateTime now);
}
