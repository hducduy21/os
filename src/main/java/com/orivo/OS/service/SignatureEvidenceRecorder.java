package com.orivo.OS.service;

import com.orivo.OS.entity.SignatureEvidence;
import com.orivo.OS.entity.SigningOtp;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.IdentityVerificationMethod;
import com.orivo.OS.repository.SignatureEvidenceRepository;
import com.orivo.OS.service.SignedPdfStore.SignedPdf;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Consumes the code of a signature and stores its evidence in the signing transaction (US-119, SD-epic-3 §24.5): both or
 * neither are committed together with the signature. Nothing here is logged (personal data).
 *
 * @author Claude Code
 */
@Component
@RequiredArgsConstructor
public class SignatureEvidenceRecorder {

    private final SignatureEvidenceRepository evidenceRepository;

    /**
     * The identity verification the signature relied on.
     *
     * @param method     how the identity was verified; null when not recorded
     * @param verifiedAt UTC wall time
     * @param verifiedBy the verifying admin's id
     */
    public record Verification(IdentityVerificationMethod method, LocalDateTime verifiedAt, UUID verifiedBy) {
    }

    /**
     * Records one customer signature.
     *
     * @param otp           the locked code that confirmed it; marked consumed
     * @param signer        the owner who signed
     * @param client        where the request came from
     * @param signedAt      the stored signing time (UTC wall time)
     * @param document      the signed document version (its key is the source PDF)
     * @param signedFileKey the key of the signed PDF
     * @param hashes        the hashes of both PDFs
     * @param verification  the identity verification
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(SigningOtp otp, User signer, ClientInfo client, LocalDateTime signedAt,
                       SigningDocument document, String signedFileKey, SignedPdf hashes, Verification verification) {
        otp.setConsumedAt(signedAt);
        evidenceRepository.save(SignatureEvidence.builder()
                .projectId(document.projectId())
                .changeRequestId(document.changeRequestId())
                .signerUserId(signer.getId())
                .signerEmail(signer.getEmail())
                .signedAt(signedAt)
                .ipAddress(client.ip())
                .userAgent(client.userAgent())
                .documentRevision(document.revision())
                .sourceSha256(hashes.sourceSha256())
                .signedSha256(hashes.signedSha256())
                .sourceFileKey(document.fileKey())
                .signedFileKey(signedFileKey)
                .otpId(otp.getId())
                .verificationMethod(verification.method())
                .verifiedAt(verification.verifiedAt())
                .verifiedBy(verification.verifiedBy())
                .build());
    }
}
