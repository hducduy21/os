package com.orivo.OS.service;

import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.ProjectStage;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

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
        Project project = project(ProjectStage.CONFIRM, ProjectStep.CONFIRM_PRICE_ESTIMATING);

        stateMachine.transition(project, ProjectStep.CONFIRM_PRICE_ESTIMATING,
                ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);

        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
        assertThat(project.getStage()).isEqualTo(ProjectStage.CONFIRM);
    }

    @Test
    void transition_fromAnyStepOfAllowedSet_moves() {
        Project project = project(ProjectStage.CONFIRM, ProjectStep.CONFIRM_PRICE_RE_ESTIMATE);

        stateMachine.transition(project,
                EnumSet.of(ProjectStep.CONFIRM_PRICE_ESTIMATING, ProjectStep.CONFIRM_PRICE_RE_ESTIMATE),
                ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);

        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION);
    }

    @Test
    void transition_projectNotAtExpectedStep_throwsInvalidStep() {
        // The move itself is in the table, but the caller expected another current step.
        Project project = project(ProjectStage.CONFIRM, ProjectStep.CONFIRM_PRICE_RE_ESTIMATE);

        assertError(() -> stateMachine.transition(project, ProjectStep.CONFIRM_PRICE_ESTIMATING,
                ProjectStep.CONFIRM_PRICE_WAITING_CONFIRMATION), ErrorCode.INVALID_STEP);

        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_RE_ESTIMATE);
    }

    @Test
    void transition_moveNotInTable_throwsInvalidStep() {
        Project project = project(ProjectStage.CONFIRM, ProjectStep.CONFIRM_PRICE_ESTIMATING);

        assertError(() -> stateMachine.transition(project, ProjectStep.CONFIRM_PRICE_ESTIMATING,
                ProjectStep.CONFIRM_PRICE_CONFIRMED), ErrorCode.INVALID_STEP);

        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_ESTIMATING);
    }

    @Test
    void transition_nullCurrentStep_throwsInvalidStep() {
        Project project = project(ProjectStage.BUILD, null);

        assertError(() -> stateMachine.transition(project, ProjectStep.REQUIREMENT_ANALYSIS,
                ProjectStep.CONFIRM_PRICE_ESTIMATING), ErrorCode.INVALID_STEP);

        assertThat(project.getStep()).isNull();
    }

    @Test
    void advanceStage_requirements_movesToConfirmPriceEstimating() {
        Project project = project(ProjectStage.REQUIREMENTS, ProjectStep.REQUIREMENT_ANALYSIS);

        assertThat(stateMachine.advanceStage(project)).isEqualTo(ProjectStage.CONFIRM);

        assertThat(project.getStage()).isEqualTo(ProjectStage.CONFIRM);
        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_ESTIMATING);
    }

    @Test
    void advanceStage_requirementsWithoutStep_throwsInvalidStepAndKeepsStage() {
        Project project = project(ProjectStage.REQUIREMENTS, null);

        assertError(() -> stateMachine.advanceStage(project), ErrorCode.INVALID_STEP);

        assertThat(project.getStage()).isEqualTo(ProjectStage.REQUIREMENTS);
    }

    @Test
    void advanceStage_build_movesToHandoverAndClearsStep() {
        Project project = project(ProjectStage.BUILD, ProjectStep.CONFIRM_CONTRACT_SIGNED);

        assertThat(stateMachine.advanceStage(project)).isEqualTo(ProjectStage.HANDOVER);

        assertThat(project.getStep()).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStage.class, names = {"CONFIRM", "HANDOVER"})
    void advanceStage_confirmOrHandover_throwsInvalidStageTransition(ProjectStage stage) {
        Project project = project(stage, null);

        assertError(() -> stateMachine.advanceStage(project), ErrorCode.INVALID_STAGE_TRANSITION);

        assertThat(project.getStage()).isEqualTo(stage);
    }

    @Test
    void completeContractSigning_awaitingIdentityVerification_movesToSignedAndBuild() {
        Project project = project(ProjectStage.CONFIRM, ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION);

        stateMachine.completeContractSigning(project);

        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_SIGNED);
        assertThat(project.getStage()).isEqualTo(ProjectStage.BUILD);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStep.class, mode = EnumSource.Mode.EXCLUDE,
            names = "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION")
    void completeContractSigning_otherStep_invalidStepAndUnchanged(ProjectStep step) {
        Project project = project(ProjectStage.CONFIRM, step);

        assertError(() -> stateMachine.completeContractSigning(project), ErrorCode.INVALID_STEP);

        assertThat(project.getStep()).isEqualTo(step);
        assertThat(project.getStage()).isEqualTo(ProjectStage.CONFIRM);
    }

    @Test
    void completeContractSigning_nullStep_invalidStep() {
        Project project = project(ProjectStage.CONFIRM, null);

        assertError(() -> stateMachine.completeContractSigning(project), ErrorCode.INVALID_STEP);

        assertThat(project.getStage()).isEqualTo(ProjectStage.CONFIRM);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectStage.class, mode = EnumSource.Mode.EXCLUDE, names = "CONFIRM")
    void completeContractSigning_stageNotConfirm_invalidStep(ProjectStage stage) {
        Project project = project(stage, ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION);

        assertError(() -> stateMachine.completeContractSigning(project), ErrorCode.INVALID_STEP);

        assertThat(project.getStage()).isEqualTo(stage);
        assertThat(project.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION);
    }

    @Test
    void advanceStage_confirmAtIdentityVerification_stillRejected() {
        Project project = project(ProjectStage.CONFIRM, ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION);

        assertError(() -> stateMachine.advanceStage(project), ErrorCode.INVALID_STAGE_TRANSITION);

        assertThat(project.getStage()).isEqualTo(ProjectStage.CONFIRM);
    }

    @Test
    void transition_changeRequestHolder_usesTheSameTableAndKeepsProjectUntouched() {
        Project project = project(ProjectStage.BUILD, null);
        ChangeRequest cr = ChangeRequest.builder().project(project).build();

        stateMachine.transition(cr, ProjectStep.REQUIREMENT_ANALYSIS, ProjectStep.CONFIRM_PRICE_ESTIMATING);

        assertThat(cr.getStep()).isEqualTo(ProjectStep.CONFIRM_PRICE_ESTIMATING);
        assertThat(project.getStage()).isEqualTo(ProjectStage.BUILD);
        assertThat(project.getStep()).isNull();
    }

    @Test
    void transition_changeRequestMoveNotInTable_throwsInvalidStepAndUnchanged() {
        ChangeRequest cr = ChangeRequest.builder().build();

        assertError(() -> stateMachine.transition(cr, ProjectStep.REQUIREMENT_ANALYSIS,
                ProjectStep.CONFIRM_CONTRACT_SIGNED), ErrorCode.INVALID_STEP);

        assertThat(cr.getStep()).isEqualTo(ProjectStep.REQUIREMENT_ANALYSIS);
    }

    @Test
    void completeContractSigning_changeRequest_movesToSignedAndBuild() {
        ChangeRequest cr = ChangeRequest.builder().stage(ProjectStage.CONFIRM)
                .step(ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION).build();

        stateMachine.completeContractSigning(cr);

        assertThat(cr.getStep()).isEqualTo(ProjectStep.CONFIRM_CONTRACT_SIGNED);
        assertThat(cr.getStage()).isEqualTo(ProjectStage.BUILD);
    }

    private static Project project(ProjectStage stage, ProjectStep step) {
        return Project.builder().stage(stage).step(step).build();
    }

    private static void assertError(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
