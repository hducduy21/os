package com.orivo.OS.service;

import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.enums.ProjectStep;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * Transactional part of the CR appendix generation (US-27-BE-2, SD-epic-4 §4.2), a separate bean so the
 * {@code REQUIRES_NEW} boundary applies: a failure rolls back only this transaction and the CR stays at
 * {@code CONFIRM_CONTRACT_GENERATING}; the price confirmation is never rolled back.
 *
 * @author Claude Code
 */
public interface ChangeRequestAppendixTx {

    /** CR steps of a first generation. */
    Set<ProjectStep> GENERATABLE_STEPS = Set.of(ProjectStep.CONFIRM_PRICE_CONFIRMED,
            ProjectStep.CONFIRM_CONTRACT_GENERATING);

    /** CR steps with an unsigned appendix. */
    Set<ProjectStep> UNSIGNED_STEPS = EnumSet.of(ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN,
            ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION);

    /**
     * Tells whether an appendix can be generated: at a {@link #GENERATABLE_STEPS} step, or again for an unsigned
     * appendix from before US-116 (revision 0, SD-epic-4 §16.2). A newer appendix is never generated again: the price
     * and content are locked, and it makes a repeated call harmless.
     *
     * @param cr the locked CR
     * @return true when generation is allowed
     */
    static boolean isGeneratable(ChangeRequest cr) {
        return GENERATABLE_STEPS.contains(cr.getStep())
                || (UNSIGNED_STEPS.contains(cr.getStep()) && cr.getCustomerSignedAt() == null
                        && cr.getAppendixRevision() == 0);
    }

    /**
     * Locks the CR ({@link ChangeRequestGuard#lockForAdmin}: 404, {@code PROJECT_CANCELLED},
     * {@code CHANGE_REQUEST_CLOSED}), checks {@link #isGeneratable} (else {@code INVALID_STEP}), renders
     * the appendix with the project contract's signer snapshot (absent -> blank), uploads to
     * a new {@link StorageKeys#changeRequestAppendix}, stores {@code appendix_file_key}/{@code appendix_generated_at},
     * {@code appendix_revision} + 1,
     * clears any identity verification (it belongs to the previous document), moves the CR to
     * {@code CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION}, records the activity and publishes
     * {@code CR_APPENDIX_READY} (owner, dedup per CR; {@code SIGNING_PROCESS_CHANGED} instead when an unsigned appendix
     * was replaced, US-118) and {@code ADMIN_CR_VERIFICATION_REQUIRED} (admins, dedup per
     * revision), both delivered after commit.
     *
     * @param crId    the CR ID
     * @param actorId the triggering user (activity actor), may be null
     */
    void generateLocked(UUID crId, UUID actorId);
}
