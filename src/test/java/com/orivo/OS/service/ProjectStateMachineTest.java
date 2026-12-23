package com.orivo.OS.service;

import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.StepHolder;
import com.orivo.OS.entity.enums.ProjectStage;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.EnumSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link ProjectStateMachine}.
 *
 * @author Claude Code
 */
class ProjectStateMachineTest {

    private final ProjectStateMachine stateMachine = new ProjectStateMachine();

    @Test
    void transition_expectedStepAndAllowedNext_movesStepAndKeepsStage() {
        Project project = project(ProjectStep.CONFIRM_PRICE_ESTIMATING);

        stateMachine.transition(project, ProjectStep.CONFIRM_PRICE_ESTIMATING,
                ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);

        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        assertThat(project.getStage()).isEqualTo(ProjectStage.CONFIRM);
    }

    @Test
    void transition_fromAnyStepOfAllowedSet_moves() {
        Project project = project(ProjectStep.CONFIRM_PRICE_RE_ESTIMATE);

        stateMachine.transition(project,
                EnumSet.of(ProjectStep.CONFIRM_PRICE_ESTIMATING, ProjectStep.CONFIRM_PRICE_RE_ESTIMATE),
                ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);

        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
    }

    @Test
    void transition_projectNotAtExpectedStep_throwsInvalidStep() {
        // The move itself is in the table, but the caller expected another current step.
        Project project = project(ProjectStep.CONFIRM_PRICE_RE_ESTIMATE);

        assertError(() -> stateMachine.transition(project, ProjectStep.CONFIRM_PRICE_ESTIMATING,
                ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION), ErrorCode.INVALID_STEP);

        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_RE_ESTIMATE);
    }

    @Test
    void transition_moveNotInTable_throwsInvalidStep() {
        Project project = project(ProjectStep.CONFIRM_PRICE_ESTIMATING);

        assertError(() -> stateMachine.transition(project, ProjectStep.CONFIRM_PRICE_ESTIMATING,
                ProjectStep.CONFIRM_PRICE_CONFIRMED), ErrorCode.INVALID_STEP);

        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_ESTIMATING);
    }

    @Test
    void transition_nullCurrentStep_throwsInvalidStep() {
        Project project = project(null);

        assertError(() -> stateMachine.transition(project, ProjectStep.REQUIREMENT_ANALYSIS,
                ProjectStep.CONFIRM_PRICE_ESTIMATING), ErrorCode.INVALID_STEP);

        assertThat(project.getStep()).isNull();
    }

    @ParameterizedTest
    @CsvSource({
            "REQUIREMENT_ANALYSIS, CONFIRM_PRICE_ESTIMATING",
            "BUILD, HANDOVER"
    })
    void advanceStage_fromRequirementAnalysisOrBuild_returnsAndSetsNextStep(ProjectStep from, ProjectStep to) {
        Project project = project(from);

        assertThat(stateMachine.advanceStage(project)).isEqualTo(to);

        assertThat(project.getStep()).isEqualTo(to);
        assertThat(project.getStage()).isEqualTo(to.getStage());
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, mode = EnumSource.Mode.EXCLUDE,
            names = {"REQUIREMENT_ANALYSIS", "BUILD"})
    void advanceStage_otherStep_invalidStageTransitionAndUnchanged(ProjectStep step) {
        Project project = project(step);

        assertError(() -> stateMachine.advanceStage(project), ErrorCode.INVALID_STAGE_TRANSITION);

        assertThat(project.getStep()).isEqualTo(step);
    }

    @Test
    void advanceBuild_changeRequestAtBuild_movesToHandover() {
        ChangeRequest cr = ChangeRequest.builder().step(ProjectStep.BUILD).build();

        stateMachine.advanceBuild(cr);

        assertThat(cr.getStep()).isEqualTo(ProjectStep.HANDOVER);
        assertThat(cr.getStage()).isEqualTo(ProjectStage.HANDOVER);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, mode = EnumSource.Mode.EXCLUDE, names = "BUILD")
    void advanceBuild_otherStep_invalidStepAndUnchanged(ProjectStep step) {
        ChangeRequest cr = ChangeRequest.builder().step(step).build();

        assertError(() -> stateMachine.advanceBuild(cr), ErrorCode.INVALID_STEP);

        assertThat(cr.getStep()).isEqualTo(step);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void completeContractSigning_signedAndVerifiedInTheOldOrder_movesToBuild(boolean changeRequest) {
        StepHolder holder = signedAndVerified(changeRequest, true, true);

        stateMachine.completeContractSigning(holder);

        assertThat(holder.getStep()).isEqualTo(ProjectStep.BUILD);
        assertThat(holder.getStage()).isEqualTo(ProjectStage.BUILD);
    }

    @ParameterizedTest
    @CsvSource({"false, false, false", "false, true, false", "false, false, true",
            "true, false, false", "true, true, false", "true, false, true"})
    void completeContractSigning_identityStepNotSignedAndVerified_invalidStep(boolean changeRequest,
                                                                             boolean signed, boolean verified) {
        StepHolder holder = signedAndVerified(changeRequest, signed, verified);

        assertError(() -> stateMachine.completeContractSigning(holder), ErrorCode.INVALID_STEP);

        assertThat(holder.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION);
    }

    @Test
    void completeContractSigning_awaitingOrivoSign_movesToBuild() {
        Project project = project(ProjectStep.CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN);

        stateMachine.completeContractSigning(project);

        assertThat(project.getStep()).isEqualTo(ProjectStep.BUILD);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, mode = EnumSource.Mode.EXCLUDE,
            names = {"CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN", "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION"})
    void completeContractSigning_otherStep_invalidStepAndUnchanged(ProjectStep step) {
        Project project = project(step);

        assertError(() -> stateMachine.completeContractSigning(project), ErrorCode.INVALID_STEP);

        assertThat(project.getStep()).isEqualTo(step);
    }

    private static StepHolder signedAndVerified(boolean changeRequest, boolean signed, boolean verified) {
        java.time.LocalDateTime at = java.time.LocalDateTime.of(2026, 12, 1, 0, 0);
        StepHolder holder = changeRequest
                ? ChangeRequest.builder().customerSignedAt(signed ? at : null)
                        .identityVerifiedAt(verified ? at : null).build()
                : Project.builder().customerSignedAt(signed ? at : null)
                        .identityVerifiedAt(verified ? at : null).build();
        holder.setStep(ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION);
        return holder;
    }

    @Test
    void completeContractSigning_nullStep_invalidStep() {
        Project project = project(null);

        assertError(() -> stateMachine.completeContractSigning(project), ErrorCode.INVALID_STEP);
    }

    @Test
    void transition_changeRequestHolder_usesTheSameTableAndKeepsProjectUntouched() {
        Project project = project(ProjectStep.BUILD);
        ChangeRequest cr = ChangeRequest.builder().project(project).build();

        stateMachine.transition(cr, ProjectStep.REQUIREMENT_ANALYSIS, ProjectStep.CONFIRM_PRICE_ESTIMATING);

        assertThat(cr.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_ESTIMATING);
        assertThat(project.getStep()).isEqualTo(ProjectStep.BUILD);
    }

    @Test
    void transition_changeRequestMoveNotInTable_throwsInvalidStepAndUnchanged() {
        ChangeRequest cr = ChangeRequest.builder().build();

        assertError(() -> stateMachine.transition(cr, ProjectStep.REQUIREMENT_ANALYSIS,
                ProjectStep.BUILD), ErrorCode.INVALID_STEP);

        assertThat(cr.getStep()).isEqualTo(ProjectStep.REQUIREMENT_ANALYSIS);
    }

    private static Project project(ProjectStep step) {
        Project project = Project.builder().build();
        project.setStep(step);
        return project;
    }

    private static void assertError(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(expected);
    }

    @Test
    void advanceStage_continuousAtBuild_hasNoHandover() {
        Project project = project(ProjectStep.BUILD);
        project.setContractType(ProjectContractType.CONTINUOUS);

        assertError(() -> stateMachine.advanceStage(project), ErrorCode.INVALID_STAGE_TRANSITION);

        assertThat(project.getStep()).isEqualTo(ProjectStep.BUILD);
    }

    @Test
    void advanceStage_continuousAtRequirementAnalysis_isUnchangedBehaviour() {
        Project project = project(ProjectStep.REQUIREMENT_ANALYSIS);
        project.setContractType(ProjectContractType.CONTINUOUS);

        assertThat(stateMachine.advanceStage(project)).isEqualTo(ProjectStep.CONFIRM_PRICE_ESTIMATING);
    }
}
