package com.orivo.OS.service;

import com.orivo.OS.entity.enums.ProjectStep;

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

    /** CR steps from which an appendix can be generated. */
    Set<ProjectStep> GENERATABLE_STEPS = Set.of(ProjectStep.CONFIRM_PRICE_CONFIRMED,
            ProjectStep.CONFIRM_CONTRACT_GENERATING);

    /**
     * Locks the CR ({@link ChangeRequestGuard#lockForAdmin}: 404, {@code PROJECT_CANCELLED},
     * {@code CHANGE_REQUEST_CLOSED}), checks the step ({@link #GENERATABLE_STEPS}, else {@code INVALID_STEP}), renders
     * the appendix with the project contract's signer snapshot (absent -> blank), uploads to
     * a new {@link StorageKeys#changeRequestAppendix}, stores {@code appendix_file_key}/{@code appendix_generated_at},
     * {@code appendix_revision} + 1, moves
     * the CR to {@code CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN} (via {@code CONTRACT_GENERATING}), records the activity
     * and publishes {@code CR_APPENDIX_READY} (delivered after commit, dedup per CR).
     *
     * @param crId    the CR ID
     * @param actorId the triggering user (activity actor), may be null
     */
    void generateLocked(UUID crId, UUID actorId);
}
