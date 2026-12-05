package com.fis.OS.service;

import com.fis.OS.entity.enums.ProjectStep;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * Locked contract generation transaction (SD-epic-3 §5.1, §12). A separate bean from {@link ContractService}
 * so the {@code REQUIRES_NEW} boundary is applied through the Spring proxy (no self-invocation).
 *
 * @author Claude Code
 */
public interface ContractGenerationTx {

    /** Steps from which a contract may be generated (migrated rows stay at PRICE_CONFIRMED). */
    Set<ProjectStep> GENERATABLE_STEPS = EnumSet.of(
            ProjectStep.CONFIRM_PRICE_CONFIRMED, ProjectStep.CONFIRM_CONTRACT_GENERATING);

    /**
     * Generates the contract PDF of a project whose contract record already exists, in its own
     * transaction ({@code REQUIRES_NEW}): locks the project row, re-checks status ACTIVE and the step
     * (a generatable step, or the legacy case {@code CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN} with a record
     * without file), renders the template, uploads to {@link StorageKeys#projectContract(UUID)} (overwrite),
     * stores {@code file_key}, {@code sign_date} (today, Asia/Ho_Chi_Minh) and {@code generated_at} on the
     * record, moves the step to {@code CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN} and notifies the owner only
     * when coming from a generatable step. Any failure rolls the transaction back (step and record unchanged).
     *
     * @param projectId the project ID
     * @throws com.fis.OS.exception.AppException {@code PROJECT_NOT_FOUND}, {@code PROJECT_NOT_ACTIVE},
     *         {@code INVALID_STEP}, {@code CONTRACT_TEMPLATE_MISSING}, {@code CONTRACT_GENERATION_FAILED}
     */
    void generateLocked(UUID projectId);

    /**
     * Whether a contract may be (re)generated at the given step for a project whose record is in the given
     * state (SD-epic-3 §3, §9.3).
     *
     * @param step             the project's current step (nullable)
     * @param recordHasFile    true if a contract record exists and has a {@code file_key}
     * @return true for {@code CONFIRM_PRICE_CONFIRMED}/{@code CONFIRM_CONTRACT_GENERATING}, or for the legacy
     *         case {@code CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN} without a generated record file
     */
    static boolean isGeneratable(ProjectStep step, boolean recordHasFile) {
        if (step == null) {
            return false;
        }
        if (GENERATABLE_STEPS.contains(step)) {
            return true;
        }
        return step == ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN && !recordHasFile;
    }
}
