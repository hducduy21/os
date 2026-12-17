package com.orivo.OS.entity;

import com.orivo.OS.entity.enums.ProjectStage;
import com.orivo.OS.entity.enums.ProjectStep;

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
     * Returns the current stage.
     *
     * @return the stage
     */
    ProjectStage getStage();

    /**
     * Sets the stage.
     *
     * @param stage the new stage
     */
    void setStage(ProjectStage stage);

    /**
     * Returns the current step within the stage.
     *
     * @return the step, may be null
     */
    ProjectStep getStep();

    /**
     * Sets the step.
     *
     * @param step the new step
     */
    void setStep(ProjectStep step);
}
