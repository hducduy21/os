package com.orivo.OS.entity;

import com.orivo.OS.entity.enums.SigningOtpVoidReason;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.domain.Persistable;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * An emailed one-time code that confirms a customer signature (US-119, SD-epic-3 §24.4), bound to the user, the
 * document (contract, or CR appendix when {@code changeRequestId} is set), its revision and the SHA-256 of the PDF.
 * Only an HMAC of the code is stored. The id is assigned in code because it is part of the HMAC input. All times are
 * UTC wall time.
 *
 * @author Claude Code
 */
@Entity
@Table(name = "signing_otps")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SigningOtp implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "project_id", nullable = false, updatable = false)
    private UUID projectId;

    /** Null = the main contract. */
    @Column(name = "change_request_id", updatable = false)
    private UUID changeRequestId;

    @Column(name = "document_revision", nullable = false, updatable = false)
    private int documentRevision;

    @Column(name = "source_sha256", nullable = false, updatable = false, length = 64)
    private String sourceSha256;

    @Column(name = "code_hash", nullable = false, updatable = false, length = 64)
    private String codeHash;

    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private LocalDateTime expiresAt;

    /** When the SMTP server accepted the email. */
    @Column(name = "sent_at")
    private LocalDateTime sentAt;

    @Column(name = "consumed_at")
    private LocalDateTime consumedAt;

    @Column(name = "voided_at")
    private LocalDateTime voidedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "void_reason", length = 30)
    private SigningOtpVoidReason voidReason;

    /** True until the entity has been persisted or loaded (drives {@link #isNew()}). */
    @Transient
    @Builder.Default
    private boolean newEntity = true;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transient
    public boolean isNew() {
        return newEntity;
    }

    /**
     * Makes the code unusable.
     *
     * @param reason why
     * @param now    the current UTC wall time
     */
    public void markVoid(SigningOtpVoidReason reason, LocalDateTime now) {
        voidedAt = now;
        voidReason = reason;
    }

    @PostPersist
    @PostLoad
    protected void markNotNew() {
        newEntity = false;
    }
}
