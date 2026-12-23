package com.orivo.OS.entity;

import com.orivo.OS.entity.enums.ProjectStage;
import com.orivo.OS.entity.enums.ProjectStep;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Anything that moves through the {@link ProjectStage}/{@link ProjectStep} lifecycle and is driven by
 * {@code ProjectStateMachine}: a {@link Project} and a {@link ChangeRequest} (SD-epic-4-change-request §8).
 *
 * @author Claude Code
 */
public interface StepHolder {

    /**
     * Returns the identifier (used for logging only).
     *
     * @return the id, may be null before the first save
     */
    UUID getId();

    /**
     * Returns the stage derived from the step (US-67: the stage is never stored).
     *
     * @return the derived stage, null only if the step is null (never for persisted rows)
     */
    default ProjectStage getStage() {
        ProjectStep step = getStep();
        return step == null ? null : step.getStage();
    }

    /**
     * Returns the current step (the only stored lifecycle field).
     *
     * @return the step, never null for persisted rows
     */
    ProjectStep getStep();

    /**
     * Returns when the customer signed the document.
     *
     * @return the time (UTC), null when not signed
     */
    LocalDateTime getCustomerSignedAt();

    /**
     * Returns when an admin verified the signer's identity.
     *
     * @return the time (UTC), null when not verified
     */
    LocalDateTime getIdentityVerifiedAt();

    /**
     * Sets the step.
     *
     * @param step the new step
     */
    void setStep(ProjectStep step);
}
