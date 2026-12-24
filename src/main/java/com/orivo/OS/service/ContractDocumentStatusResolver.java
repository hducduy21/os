package com.orivo.OS.service;

import com.orivo.OS.entity.enums.ContractDocumentStatus;
import com.orivo.OS.entity.enums.ProjectStep;

import java.time.LocalDateTime;

/**
 * Pure decision table of the contract document status (US-61, SD-epic-6 §4.2), evaluated in this order:
 * <ol>
 *     <li>Orivo signed -> {@code FULLY_SIGNED};</li>
 *     <li>holder closed (project CANCELLED; CR CANCELLED or REJECTED) -> {@code CANCELLED};</li>
 *     <li>customer signed -> {@code AWAITING_ORIVO_SIGNATURE}, or {@code AWAITING_IDENTITY_VERIFICATION} when the
 *     identity is not verified (signed in the order used before US-116);</li>
 *     <li>not signed -> {@code AWAITING_IDENTITY_VERIFICATION} at that step, else
 *     {@code AWAITING_CUSTOMER_SIGNATURE}.</li>
 * </ol>
 *
 * @author Claude Code
 */
public final class ContractDocumentStatusResolver {

    private ContractDocumentStatusResolver() {
    }

    /**
     * Resolves the status of one document.
     *
     * @param holderClosed       whether the project / CR was closed (cancelled, rejected) before full signing
     * @param step               current step of the project / CR
     * @param customerSignedAt   customer signature time, may be null
     * @param identityVerifiedAt identity verification time, may be null
     * @param orivoSignedAt      Orivo signature time, may be null
     * @return the status, never null
     */
    public static ContractDocumentStatus resolve(boolean holderClosed, ProjectStep step,
                                                 LocalDateTime customerSignedAt, LocalDateTime identityVerifiedAt,
                                                 LocalDateTime orivoSignedAt) {
        if (orivoSignedAt != null) {
            return ContractDocumentStatus.FULLY_SIGNED;
        }
        if (holderClosed) {
            return ContractDocumentStatus.CANCELLED;
        }
        if (customerSignedAt != null) {
            return identityVerifiedAt != null
                    ? ContractDocumentStatus.AWAITING_ORIVO_SIGNATURE
                    : ContractDocumentStatus.AWAITING_IDENTITY_VERIFICATION;
        }
        return step == ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION
                ? ContractDocumentStatus.AWAITING_IDENTITY_VERIFICATION
                : ContractDocumentStatus.AWAITING_CUSTOMER_SIGNATURE;
    }
}
