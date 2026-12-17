package com.orivo.OS.service;

import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.StepHolder;
import com.orivo.OS.entity.enums.ProjectStage;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.Set;

/**
 * Single place that moves a {@link StepHolder} (a {@link Project} or a {@code ChangeRequest},
 * SD-epic-4-change-request §8) between steps and stages (SD-epic-3-contract-signing §3). Both use the same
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
     * Completes contract signing after the Orivo signature (US-23, SD-epic-3 §22.3): step
     * {@code CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION} -> {@code CONFIRM_CONTRACT_SIGNED} through the
     * transition table, and stage CONFIRM -> BUILD (progress follows the stage). This is the only path from CONFIRM
     * to BUILD; {@link #advanceStage(Project)} keeps rejecting CONFIRM. The deprecated
     * {@code CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN} is not accepted as a start step.
     *
     * Also used for a change request appendix (US-30): the CR moves to {@code CONFIRM_CONTRACT_SIGNED} + stage BUILD.
     *
     * @param project the project or change request (mutated, not persisted)
     * @throws AppException {@link ErrorCode#INVALID_STEP} if the holder is not in stage CONFIRM at step
     *                      {@code CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION}
     */
    public void completeContractSigning(StepHolder project) {
        log.info("completeContractSigning - start");
        if (project.getStage() != ProjectStage.CONFIRM) {
            log.warn("completeContractSigning - rejected holder={} stage={}", project.getId(), project.getStage());
            throw new AppException(ErrorCode.INVALID_STEP);
        }
        transition(project, ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION,
                ProjectStep.CONFIRM_CONTRACT_SIGNED);
        project.setStage(ProjectStage.BUILD);
        log.info("completeContractSigning - end");
    }

    /**
     * Advances the project to the next stage through the admin "advance stage" action.
     * REQUIREMENTS (step {@code REQUIREMENT_ANALYSIS}) -> CONFIRM / {@code CONFIRM_PRICE_ESTIMATING};
     * BUILD -> HANDOVER (step null). CONFIRM -> BUILD is only reachable through the Orivo signature,
     * and HANDOVER is final.
     *
     * @param project the project (mutated)
     * @return the new stage
     * @throws AppException {@link ErrorCode#INVALID_STAGE_TRANSITION} for CONFIRM and HANDOVER,
     *                      {@link ErrorCode#INVALID_STEP} if a REQUIREMENTS project is not at
     *                      {@code REQUIREMENT_ANALYSIS}
     */
    public ProjectStage advanceStage(Project project) {
        log.info("advanceStage - start");
        ProjectStage current = project.getStage();
        switch (current) {
            case REQUIREMENTS -> {
                transition(project, ProjectStep.REQUIREMENT_ANALYSIS, ProjectStep.CONFIRM_PRICE_ESTIMATING);
                project.setStage(ProjectStage.CONFIRM);
            }
            case BUILD -> {
                project.setStage(ProjectStage.HANDOVER);
                project.setStep(null);
            }
            case CONFIRM, HANDOVER -> {
                log.warn("advanceStage - rejected project={} stage={}", project.getId(), current);
                throw new AppException(ErrorCode.INVALID_STAGE_TRANSITION);
            }
        }
        log.info("advanceStage - end");
        return project.getStage();
    }
}
