package com.orivo.OS.service;

import com.orivo.OS.config.SignCodeProperties;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.SigningOtp;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.SigningOtpVoidReason;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.RateLimitedException;
import com.orivo.OS.repository.ContractRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.SigningOtpRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Database side of the emailed signing codes (US-119, US-120, SD-epic-3 §24.4). Lock order: project row, CR row (appendix), code row. The code
 * is never logged. {@code REQUIRES_NEW} methods also keep their entities out of the request's open-in-view persistence
 * context, where the signing transaction must load fresh, writable ones.
 *
 * @author Claude Code
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SigningCodeTx {

    /** How long a code is valid, from its creation. */
    public static final Duration TTL = Duration.ofMinutes(10);
    /** Minimum time between two codes of a document. */
    public static final Duration RESEND_COOLDOWN = Duration.ofSeconds(60);
    /** Wrong tries after which a code is void. */
    public static final int MAX_ATTEMPTS = 5;

    static final String USER_BUCKET = "sign-code-user";
    static final String IP_BUCKET = "sign-code-ip";

    private final ProjectRepository projectRepository;
    private final ContractRepository contractRepository;
    private final ChangeRequestGuard changeRequestGuard;
    private final SigningOtpRepository otpRepository;
    private final NotificationPreferencePolicy preferencePolicy;
    private final SignCodes signCodes;
    private final RequestRateLimiter rateLimiter;
    private final SignCodeProperties properties;
    private final EntityManager entityManager;
    private final Clock clock;

    /**
     * Result of checking an entered code.
     *
     * @param error        {@code SIGN_CODE_INVALID}, {@code SIGN_CODE_EXPIRED}, {@code SIGN_CODE_VOID}, or null when the
     *                     code is correct
     * @param attemptsLeft tries left after a wrong code, else 0
     */
    public record CodeCheck(ErrorCode error, int attemptsLeft) {
    }

    /**
     * Checks without a lock whether the owner may sign the contract now, so that a blocked request neither reads the
     * PDF nor uses up a try.
     *
     * @param projectId the project ID
     * @param actorId   the caller
     * @return the current document version
     * @throws AppException the errors of {@link ContractSignGuard}, {@code PROJECT_NOT_FOUND}
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public SigningDocument openContract(UUID projectId, UUID actorId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_NOT_FOUND));
        ContractSignGuard.requireOwnerAtStep(project, actorId);
        return ContractSignGuard.requireDocument(project, contractOf(projectId));
    }

    /**
     * Checks without a lock whether the owner may sign the CR appendix now (US-120), as {@link #openContract}.
     *
     * @param crId    the CR ID
     * @param actorId the caller
     * @return the current document version
     * @throws AppException the errors of {@link ChangeRequestGuard#lockForOwner} and {@link AppendixSignGuard}
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public SigningDocument openAppendix(UUID crId, UUID actorId) {
        return AppendixSignGuard.requireDocument(changeRequestGuard.readForOwner(crId, actorId));
    }

    /**
     * Rejects a code request that comes too early; repeated under the lock when the code is stored.
     *
     * @param document the document
     * @param userId   the user
     * @throws RateLimitedException {@code SIGN_CODE_COOLDOWN} with the seconds left
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public void requireCooldownOver(SigningDocument document, UUID userId) {
        checkCooldown(document, userId, AppTime.nowUtc(clock));
    }

    /**
     * Stores a new code for the contract and voids the previous one (Tx1). Everything is checked again under the
     * project lock; the hourly limits are counted last, so a refused request does not use them up.
     *
     * @param document  the version the PDF was hashed for
     * @param actorId   the caller
     * @param sourceSha256 SHA-256 of that PDF
     * @param clientIp  {@code request.getRemoteAddr()}
     * @return the code to email
     * @throws AppException as {@link #openContract}, {@code DOCUMENT_CHANGED} when the contract was regenerated
     *                      meanwhile, {@code SIGN_CODE_COOLDOWN}, {@code TOO_MANY_REQUESTS}
     */
    @Transactional
    public IssuedSignCode issueForContract(SigningDocument document, UUID actorId, String sourceSha256,
                                           String clientIp) {
        UUID projectId = document.projectId();
        log.info("issueForContract - start: project={}", projectId);
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new AppException(ErrorCode.PROJECT_NOT_FOUND));
        entityManager.refresh(project, LockModeType.PESSIMISTIC_WRITE);
        User owner = ContractSignGuard.requireOwnerAtStep(project, actorId);
        Contract contract = contractOf(projectId);
        entityManager.refresh(contract);
        requireUnchanged(document, ContractSignGuard.requireDocument(project, contract));
        IssuedSignCode issued = issue(document, project, owner, null, sourceSha256, clientIp);
        log.info("issueForContract - end: project={} otp={}", projectId, issued.otpId());
        return issued;
    }

    /**
     * Stores a new code for a CR appendix and voids the previous one (Tx1, US-120), as {@link #issueForContract} but
     * under the CR locks (project shared, CR exclusive).
     *
     * @param document     the version the PDF was hashed for
     * @param actorId      the caller
     * @param sourceSha256 SHA-256 of that PDF
     * @param clientIp     {@code request.getRemoteAddr()}
     * @return the code to email
     * @throws AppException as {@link #openAppendix}, {@code DOCUMENT_CHANGED}, {@code SIGN_CODE_COOLDOWN},
     *                      {@code TOO_MANY_REQUESTS}
     */
    @Transactional
    public IssuedSignCode issueForAppendix(SigningDocument document, UUID actorId, String sourceSha256,
                                           String clientIp) {
        UUID crId = document.changeRequestId();
        log.info("issueForAppendix - start: cr={}", crId);
        ChangeRequest cr = changeRequestGuard.lockForOwner(crId, actorId);
        requireUnchanged(document, AppendixSignGuard.requireDocument(cr));
        Project project = cr.getProject();
        IssuedSignCode issued = issue(document, project, project.getCustomer(), ChangeRequestMapper.code(cr.getSeq()),
                sourceSha256, clientIp);
        log.info("issueForAppendix - end: cr={} otp={}", crId, issued.otpId());
        return issued;
    }

    /**
     * Records that the SMTP server accepted the email (Tx2).
     *
     * @param otpId the code id
     * @return false when the code was voided while it was being sent (replaced, or the document changed)
     */
    @Transactional
    public boolean markSent(UUID otpId) {
        SigningOtp otp = require(otpId);
        otp.setSentAt(AppTime.nowUtc(clock));
        return otp.getVoidedAt() == null;
    }

    /**
     * Voids a code whose email could not be sent (Tx2); it then does not count for the resend cooldown.
     *
     * @param otpId the code id
     */
    @Transactional
    public void markSendFailed(UUID otpId) {
        voidIfOpen(require(otpId), SigningOtpVoidReason.SEND_FAILED);
    }

    /**
     * Checks an entered code and counts a wrong try (Tx A). Never throws for a wrong code: the count must be
     * committed, whatever happens to the signature afterwards. The last allowed wrong try voids the code.
     *
     * @param document the current document version
     * @param userId   the signer
     * @param code     the entered code (6 digits)
     * @return the result
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public CodeCheck check(SigningDocument document, UUID userId, String code) {
        SigningOtp otp = otpRepository.findOpenForUpdate(document.documentId(), userId).orElse(null);
        ErrorCode unusable = unusableReason(otp, document);
        if (unusable != null) {
            log.warn("check - rejected {}: {}", document, unusable);
            return new CodeCheck(unusable, 0);
        }
        if (signCodes.matches(otp.getId(), code, otp.getCodeHash())) {
            return new CodeCheck(null, 0);
        }
        otp.setFailedAttempts(otp.getFailedAttempts() + 1);
        int left = Math.max(0, MAX_ATTEMPTS - otp.getFailedAttempts());
        if (left == 0) {
            otp.markVoid(SigningOtpVoidReason.TOO_MANY_ATTEMPTS, AppTime.nowUtc(clock));
        }
        log.warn("check - wrong code: otp={} attemptsLeft={}", otp.getId(), left);
        return new CodeCheck(ErrorCode.SIGN_CODE_INVALID, left);
    }

    /**
     * Locks the code accepted by {@link #check} inside the signing transaction (Tx B, document rows already locked) and
     * checks it again.
     *
     * @param document the document version found under the lock
     * @param userId   the signer
     * @param code     the entered code
     * @return the locked code; the caller marks it consumed
     * @throws AppException {@code SIGN_CODE_EXPIRED}, {@code SIGN_CODE_VOID} (also when another code replaced it)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public SigningOtp requireUsable(SigningDocument document, UUID userId, String code) {
        SigningOtp otp = otpRepository.findOpenForUpdate(document.documentId(), userId).orElse(null);
        ErrorCode unusable = unusableReason(otp, document);
        if (unusable == null && !signCodes.matches(otp.getId(), code, otp.getCodeHash())) {
            unusable = ErrorCode.SIGN_CODE_VOID;
        }
        if (unusable != null) {
            log.warn("requireUsable - rejected {}: {}", document, unusable);
            throw new AppException(unusable);
        }
        return otp;
    }

    /**
     * Voids the open code of a document in the caller's transaction (regeneration, or CR withdrawal; the caller
     * holds the document's row lock).
     *
     * @param documentId the Change Request id of an appendix, or the project id of the contract
     * @param reason     why
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void voidOpen(UUID documentId, SigningOtpVoidReason reason) {
        int voided = otpRepository.voidOpen(documentId, reason, AppTime.nowUtc(clock));
        log.info("voidOpen - document={} reason={} voided={}", documentId, reason, voided);
    }

    /**
     * Voids the open code in an own transaction, after a signing transaction that found another PDF rolled back.
     *
     * @param documentId the document
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void voidAfterDocumentChange(UUID documentId) {
        voidOpen(documentId, SigningOtpVoidReason.DOCUMENT_CHANGED);
    }

    private IssuedSignCode issue(SigningDocument document, Project project, User owner, String crCode,
                                 String sourceSha256, String clientIp) {
        LocalDateTime now = AppTime.nowUtc(clock);
        checkCooldown(document, owner.getId(), now);
        String userKey = owner.getId().toString();
        // neither limit is used up by a request that the other one refuses
        rateLimiter.requireAvailable(USER_BUCKET, userKey, properties.getMaxPerUser());
        rateLimiter.acquire(IP_BUCKET, ClientIps.keyOf(clientIp), properties.getMaxPerIp(), properties.getWindow());
        rateLimiter.acquire(USER_BUCKET, userKey, properties.getMaxPerUser(), properties.getWindow());
        voidOpen(document.documentId(), SigningOtpVoidReason.REPLACED);
        UUID id = UUID.randomUUID();
        String code = signCodes.generate();
        otpRepository.saveAndFlush(SigningOtp.builder()
                .id(id)
                .userId(owner.getId())
                .projectId(document.projectId())
                .changeRequestId(document.changeRequestId())
                .documentRevision(document.revision())
                .sourceSha256(sourceSha256)
                .codeHash(signCodes.hash(id, code))
                .createdAt(now)
                .expiresAt(now.plus(TTL))
                .build());
        return new IssuedSignCode(id, code, owner.getEmail(), preferencePolicy.of(owner.getId()).language(),
                project.getId(), project.getName(), document.changeRequestId(), crCode, now.plus(TTL),
                now.plus(RESEND_COOLDOWN));
    }

    private static void requireUnchanged(SigningDocument expected, SigningDocument current) {
        if (!expected.equals(current)) {
            log.warn("requireUnchanged - rejected {}: document changed", expected);
            throw new AppException(ErrorCode.DOCUMENT_CHANGED);
        }
    }

    /** A code still being sent counts, so two parallel requests give one email. */
    private void checkCooldown(SigningDocument document, UUID userId, LocalDateTime now) {
        List<LocalDateTime> latest = otpRepository.findCreatedAt(document.documentId(), userId, Limit.of(1));
        if (latest.isEmpty()) {
            return;
        }
        long millisLeft = Duration.between(now, latest.getFirst().plus(RESEND_COOLDOWN)).toMillis();
        if (millisLeft > 0) {
            log.warn("checkCooldown - rejected {}: a code was sent recently", document);
            throw new RateLimitedException(ErrorCode.SIGN_CODE_COOLDOWN, (millisLeft + 999) / 1000);
        }
    }

    private ErrorCode unusableReason(SigningOtp otp, SigningDocument document) {
        if (otp == null || otp.getDocumentRevision() != document.revision()) {
            return ErrorCode.SIGN_CODE_VOID;
        }
        return AppTime.nowUtc(clock).isBefore(otp.getExpiresAt()) ? null : ErrorCode.SIGN_CODE_EXPIRED;
    }

    private void voidIfOpen(SigningOtp otp, SigningOtpVoidReason reason) {
        if (otp.getVoidedAt() == null && otp.getConsumedAt() == null) {
            otp.markVoid(reason, AppTime.nowUtc(clock));
        }
    }

    private SigningOtp require(UUID otpId) {
        return otpRepository.findByIdForUpdate(otpId)
                .orElseThrow(() -> new IllegalStateException("signing code row not found: " + otpId));
    }

    private Contract contractOf(UUID projectId) {
        return contractRepository.findByProjectId(projectId)
                .orElseThrow(() -> new AppException(ErrorCode.CONTRACT_NOT_FOUND));
    }
}
