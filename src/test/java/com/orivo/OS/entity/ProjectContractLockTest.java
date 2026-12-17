package com.orivo.OS.entity;

import com.orivo.OS.entity.enums.ProjectStage;
import com.orivo.OS.entity.enums.ProjectStep;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link Project#isContractDataLocked()} (US-40).
 *
 * @author Claude Code
 */
class ProjectContractLockTest {

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "BUILD, NULL, true",
            "HANDOVER, NULL, true",
            "BUILD, CONFIRM_PRICE_ESTIMATING, true",
            "REQUIREMENTS, NULL, false",
            "REQUIREMENTS, REQUIREMENT_ANALYSIS, false",
            "CONFIRM, NULL, false",
            "CONFIRM, CONFIRM_PRICE_ESTIMATING, false",
            "CONFIRM, CONFIRM_PRICE_WAITING_CONFIRMATION, false",
            "CONFIRM, CONFIRM_PRICE_RE_ESTIMATE, false",
            "CONFIRM, CONFIRM_PRICE_CONFIRMED, true",
            "CONFIRM, CONFIRM_CONTRACT_GENERATING, true",
            "CONFIRM, CONFIRM_CONTRACT_SIGNED, true"
    })
    void isContractDataLocked_byStageAndStep(ProjectStage stage, ProjectStep step, boolean expected) {
        Project project = Project.builder().stage(stage).step(step).build();

        assertThat(project.isContractDataLocked()).isEqualTo(expected);
    }
}
