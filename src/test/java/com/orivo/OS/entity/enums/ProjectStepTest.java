package com.orivo.OS.entity.enums;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the {@link ProjectStep} transition table, {@link ProjectStage} progress
 * and {@link PriceDecision} parsing.
 *
 * @author Claude Code
 */
class ProjectStepTest {

    /** Expected table: step, owning stage, allowed next steps ('|' separated). */
    @ParameterizedTest
    @CsvSource({
            "REQUIREMENT_ANALYSIS, REQUIREMENTS, CONFIRM_PRICE_ESTIMATING",
            "CONFIRM_PRICE_ESTIMATING, CONFIRM, CONFIRM_PRICE_WAITING_CONFIRMATION",
            "CONFIRM_PRICE_WAITING_CONFIRMATION, CONFIRM, CONFIRM_PRICE_WAITING_CONFIRMATION|CONFIRM_PRICE_CONFIRMED|CONFIRM_PRICE_RE_ESTIMATE",
            "CONFIRM_PRICE_CONFIRMED, CONFIRM, CONFIRM_CONTRACT_GENERATING",
            "CONFIRM_PRICE_RE_ESTIMATE, CONFIRM, CONFIRM_PRICE_WAITING_CONFIRMATION",
            "CONFIRM_CONTRACT_GENERATING, CONFIRM, CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN|CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION",
            "CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN, CONFIRM, CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION|CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN",
            "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION, CONFIRM, CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION|CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN|CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN|BUILD",
            "CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN, CONFIRM, BUILD",
            "CONFIRM_CONTRACT_SIGNED, CONFIRM, ''",
            "BUILD, BUILD, HANDOVER",
            "HANDOVER, HANDOVER, ''"
    })
    void transitionTable_matchesDesign(ProjectStep step, ProjectStage stage, String next) {
        List<ProjectStep> expected = Arrays.stream(next.split("\\|"))
                .filter(name -> !name.isEmpty())
                .map(ProjectStep::valueOf)
                .toList();

        assertThat(step.getStage()).isEqualTo(stage);
        assertThat(step.nextSteps()).containsExactlyInAnyOrderElementsOf(expected);
        for (ProjectStep candidate : ProjectStep.values()) {
            assertThat(step.canTransitionTo(candidate)).as("%s -> %s", step, candidate)
                    .isEqualTo(expected.contains(candidate));
        }
    }

    @ParameterizedTest
    @EnumSource(ProjectStep.class)
    void canTransitionTo_null_isFalse(ProjectStep step) {
        assertThat(step.canTransitionTo(null)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(ProjectStep.class)
    void isPriceLocked_fromPriceConfirmedOnwards(ProjectStep step) {
        boolean expected = step == ProjectStep.CONFIRM_PRICE_CONFIRMED
                || step.name().startsWith("CONFIRM_CONTRACT_")
                || step == ProjectStep.BUILD || step == ProjectStep.HANDOVER;

        assertThat(step.isPriceLocked()).isEqualTo(expected);
    }

    @ParameterizedTest
    @EnumSource(ProjectStep.class)
    void locksContractData_fromPriceConfirmedOnwards(ProjectStep step) {
        boolean expected = List.of("CONFIRM_PRICE_CONFIRMED", "CONFIRM_CONTRACT_GENERATING",
                "CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN", "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION",
                "CONFIRM_CONTRACT_AWAITING_ORIVO_SIGN", "CONFIRM_CONTRACT_SIGNED", "BUILD", "HANDOVER").contains(step.name());

        assertThat(step.locksContractData()).isEqualTo(expected);
    }

    @Test
    void stages_orderAndProgress() {
        assertThat(ProjectStage.values()).extracting(Enum::name)
                .containsExactly("REQUIREMENTS", "CONFIRM", "BUILD", "HANDOVER");
        assertThat(ProjectStage.values()).extracting(ProjectStage::getProgress).containsExactly(10, 30, 75, 100);
    }

    @ParameterizedTest
    @EnumSource(ProjectStep.class)
    void isSigned_onlyAfterBothSignatures(ProjectStep step) {
        assertThat(step.isSigned())
                .isEqualTo(List.of("CONFIRM_CONTRACT_SIGNED", "BUILD", "HANDOVER").contains(step.name()));
    }

    @ParameterizedTest
    @CsvSource({"REQUIREMENTS", "CONFIRM", "BUILD", "HANDOVER"})
    void stageSteps_areExactlyTheStepsWithThePrefix(ProjectStage stage) {
        List<ProjectStep> expected = Arrays.stream(ProjectStep.values())
                .filter(step -> stage == ProjectStage.REQUIREMENTS
                        ? step == ProjectStep.REQUIREMENT_ANALYSIS : step.name().startsWith(stage.name()))
                .toList();

        assertThat(stage.steps()).isNotEmpty().containsExactlyInAnyOrderElementsOf(expected);
    }

    @Test
    void priceDecisionFromValue_parsesKnownValuesOnly() {
        assertThat(PriceDecision.fromValue("CONFIRMED")).isEqualTo(PriceDecision.CONFIRMED);
        assertThat(PriceDecision.fromValue("RE_ESTIMATE")).isEqualTo(PriceDecision.RE_ESTIMATE);
        assertThat(PriceDecision.fromValue("WAITING_CONFIRMATION")).isNull();
        assertThat(PriceDecision.fromValue("")).isNull();
        assertThat(PriceDecision.fromValue(null)).isNull();
    }
}
