package com.orivo.OS.entity;

import com.orivo.OS.entity.enums.ProjectStep;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link Project#isContractDataLocked()} (US-40).
 *
 * @author Claude Code
 */
class ProjectContractLockTest {

    @ParameterizedTest
    @EnumSource(ProjectStep.class)
    void isContractDataLocked_byStep(ProjectStep step) {
        boolean expected = !Set.of("REQUIREMENT_ANALYSIS", "CONFIRM_PRICE_ESTIMATING",
                "CONFIRM_PRICE_WAITING_CONFIRMATION", "CONFIRM_PRICE_RE_ESTIMATE").contains(step.name());

        Project project = Project.builder().step(step).build();

        assertThat(project.isContractDataLocked()).isEqualTo(expected);
    }
}
