package com.orivo.OS.service;

import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.StepHolder;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.Set;

/**
 * Single place that moves a {@link StepHolder} (a {@link Project} or a {@code ChangeRequest},
 * SD-epic-4-change-request §8) between steps (SD-epic-3-contract-signing §3, §23; the stage is derived). Both use the same
 * {@link ProjectStep} transition table. Stateless; it mutates the given holder but does not persist it,
 * so callers keep transaction and persistence control.
 *
 * @author Claude Code
 */
@Slf4j
@Component
public class ProjectStateMachine {

    /**
     * Moves the holder (project or change request) from {@code expected} to {@code next}.
     *
     * @param project  the project or change request (mutated)
     * @param expected the step the project must currently be at
     * @param next     the target step
     * @throws AppException {@link ErrorCode#INVALID_STEP} if the project is not at {@code expected}
     *                      or the transition is not in the table
     */
    public void transition(StepHolder project, ProjectStep expected, ProjectStep next) {
        transition(project, EnumSet.of(expected), next);
    }

    /**
     * Moves the holder (project or change request) to {@code next} from any of the {@code allowedFrom} steps.
     *
     * @param project     the project or change request (mutated)
     * @param allowedFrom steps the project may currently be at
     * @param next        the target step
     * @throws AppException {@link ErrorCode#INVALID_STEP} if the current step is not allowed
     *                      or the transition is not in the table
     */
    public void transition(StepHolder project, Set<ProjectStep> allowedFrom, ProjectStep next) {
        log.info("transition - start");
        ProjectStep current = project.getStep();
        if (current == null || !allowedFrom.contains(current) || !current.canTransitionTo(next)) {
            log.warn("transition - rejected holder={} current={} next={}", project.getId(), current, next);
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        project.setStep(next);
        log.info("transition - end");
    }

    /**
     * Completes contract signing after the Orivo signature (US-23, SD-epic-3 §24.1): {@code BUILD} from
     * {@code CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN}, or from {@code CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION}
     * for a document signed in the old order, which must be customer-signed and verified. This is the only path into
     * BUILD. Also used for a change request appendix (US-30).
     *
     * @param project the project or change request (mutated, not persisted)
     * @throws AppException {@link ErrorCode#INVALID_STEP} in any other case
     */
    public void completeContractSigning(StepHolder project) {
        log.info("completeContractSigning - start");
        boolean signedAndVerified = project.getCustomerSignedAt() != null && project.getIdentityVerifiedAt() != null;
        if (project.getStep() == ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION && !signedAndVerified) {
            log.warn("completeContractSigning - rejected holder={}: not signed or not verified", project.getId());
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        transition(project, EnumSet.of(ProjectStep.CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN,
                ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION), ProjectStep.BUILD);
        log.info("completeContractSigning - end");
    }

    /**
     * Advances the project through the admin "advance stage" action (US-67, SD-epic-3 §23.1):
     * {@code REQUIREMENT_ANALYSIS} -> {@code CONFIRM_PRICE_ESTIMATING} (analysis begins) and {@code BUILD} ->
     * {@code HANDOVER}. BUILD is only reachable through the Orivo signature, and HANDOVER is final. A continuous
     * project has no HANDOVER: it stays at BUILD until it is completed or cancelled (US-141).
     *
     * @param project the project (mutated)
     * @return the new step
     * @throws AppException {@link ErrorCode#INVALID_STAGE_TRANSITION} for any other step
     */
    public ProjectStep advanceStage(Project project) {
        log.info("advanceStage - start");
        ProjectStep current = project.getStep();
        ProjectStep next;
        if (current == ProjectStep.REQUIREMENT_ANALYSIS) {
            next = ProjectStep.CONFIRM_PRICE_ESTIMATING;
        } else if (current == ProjectStep.BUILD
                && ProjectContractType.orDefault(project.getContractType()).hasHandover()) {
            next = ProjectStep.HANDOVER;
        } else {
            log.warn("advanceStage - rejected project={} step={}", project.getId(), current);
            throw new AppException(ErrorCode.INVALID_STAGE_TRANSITION);
        }
        transition(project, current, next);
        log.info("advanceStage - end");
        return next;
    }

    /**
     * Moves a holder (used by change requests, US-65) from {@code BUILD} to {@code HANDOVER}.
     *
     * @param holder the project or change request (mutated, not persisted)
     * @throws AppException {@link ErrorCode#INVALID_STEP} if the holder is not at {@code BUILD}
     */
    public void advanceBuild(StepHolder holder) {
        log.info("advanceBuild - start");
        transition(holder, ProjectStep.BUILD, ProjectStep.HANDOVER);
        log.info("advanceBuild - end");
    }
}
