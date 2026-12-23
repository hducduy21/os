package com.orivo.OS.entity;

import com.orivo.OS.entity.enums.IdentityVerificationMethod;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Evidence of one customer signature (US-119, SD-epic-3 §24.5): who signed which PDF, when, from where, and how the
 * identity had been verified. Insert only ({@link Immutable}, no setters, no endpoint). Email and IP address are
 * personal data: never logged, so there is deliberately no generated {@code toString}.
 *
 * @author Claude Code
 */
@Entity
@Immutable
@Table(name = "signature_evidence")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SignatureEvidence {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "project_id", nullable = false, updatable = false)
    private UUID projectId;

    /** Null = the main contract. */
    @Column(name = "change_request_id", updatable = false)
    private UUID changeRequestId;

    @Column(name = "signer_user_id", nullable = false, updatable = false)
    private UUID signerUserId;

    /** Account email the code was sent to. */
    @Column(name = "signer_email", nullable = false, updatable = false, length = 255)
    private String signerEmail;

    /** UTC wall time; equals {@code customer_signed_at} of the document. */
    @Column(name = "signed_at", nullable = false, updatable = false)
    private LocalDateTime signedAt;

    @Column(name = "ip_address", nullable = false, updatable = false, length = 45)
    private String ipAddress;

    /** Sent by the client, only indicative. */
    @Column(name = "user_agent", updatable = false, length = 512)
    private String userAgent;

    @Column(name = "document_revision", nullable = false, updatable = false)
    private int documentRevision;

    /** The PDF before the signature was drawn. */
    @Column(name = "source_sha256", nullable = false, updatable = false, length = 64)
    private String sourceSha256;

    /** The PDF with the customer's signature. */
    @Column(name = "signed_sha256", nullable = false, updatable = false, length = 64)
    private String signedSha256;

    /** Private storage key, never exposed. */
    @Column(name = "source_file_key", nullable = false, updatable = false, length = 512)
    private String sourceFileKey;

    /** Private storage key, never exposed. */
    @Column(name = "signed_file_key", nullable = false, updatable = false, length = 512)
    private String signedFileKey;

    /** The code that confirmed the signature. */
    @Column(name = "otp_id", nullable = false, updatable = false, unique = true)
    private UUID otpId;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_method", updatable = false, length = 20)
    private IdentityVerificationMethod verificationMethod;

    @Column(name = "verified_at", nullable = false, updatable = false)
    private LocalDateTime verifiedAt;

    @Column(name = "verified_by", nullable = false, updatable = false)
    private UUID verifiedBy;
}
