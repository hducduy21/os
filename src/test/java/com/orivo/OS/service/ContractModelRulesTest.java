package com.orivo.OS.service;

import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link ContractModelRules} (US-137).
 *
 * @author Claude Code
 */
class ContractModelRulesTest {

    @Test
    void requireAvailable_acceptsNullFixedPriceAndContinuous() {
        assertThatCode(() -> {
            ContractModelRules.requireAvailable(null);
            ContractModelRules.requireAvailable(ProjectContractType.FIXED_PRICE);
            ContractModelRules.requireAvailable(ProjectContractType.CONTINUOUS);
        }).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @EnumSource(value = ProjectContractType.class, names = {"TIME_MATERIAL", "RETAINER"})
    void requireAvailable_refusesUnbuiltTypes(ProjectContractType type) {
        assertCode(() -> ContractModelRules.requireAvailable(type), ErrorCode.INVALID_CONTRACT_TYPE);
    }

    @Test
    void requireFixedPriceAndRequireContinuous_areOpposites() {
        Project fixed = project(ProjectContractType.FIXED_PRICE, ProjectStep.BUILD);
        Project continuous = project(ProjectContractType.CONTINUOUS, ProjectStep.BUILD);
        Project legacy = project(null, ProjectStep.BUILD);

        assertThatCode(() -> ContractModelRules.requireFixedPrice(fixed)).doesNotThrowAnyException();
        assertThatCode(() -> ContractModelRules.requireFixedPrice(legacy)).doesNotThrowAnyException();
        assertThatCode(() -> ContractModelRules.requireContinuous(continuous)).doesNotThrowAnyException();
        assertCode(() -> ContractModelRules.requireFixedPrice(continuous), ErrorCode.WRONG_CONTRACT_MODEL);
        assertCode(() -> ContractModelRules.requireContinuous(fixed), ErrorCode.WRONG_CONTRACT_MODEL);
        assertCode(() -> ContractModelRules.requireContinuous(legacy), ErrorCode.WRONG_CONTRACT_MODEL);
    }

    @ParameterizedTest
    @EnumSource(ProjectStep.class)
    void requireChangeable_sameTypeOrNotSentAlwaysPasses(ProjectStep step) {
        assertThatCode(() -> {
            ContractModelRules.requireChangeable(project(ProjectContractType.CONTINUOUS, step), null);
            ContractModelRules.requireChangeable(project(ProjectContractType.CONTINUOUS, step),
                    ProjectContractType.CONTINUOUS);
            ContractModelRules.requireChangeable(project(null, step), ProjectContractType.FIXED_PRICE);
        }).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @EnumSource(ProjectStep.class)
    void requireChangeable_differentTypeOnlyAtRequirementAnalysis(ProjectStep step) {
        ThrowingCallable call = () -> ContractModelRules.requireChangeable(project(null, step),
                ProjectContractType.CONTINUOUS);

        if (step == ProjectStep.REQUIREMENT_ANALYSIS) {
            assertThatCode(call).doesNotThrowAnyException();
        } else {
            assertCode(call, ErrorCode.CONTRACT_TYPE_NOT_CHANGEABLE);
        }
    }

    private static Project project(ProjectContractType type, ProjectStep step) {
        return Project.builder().contractType(type).step(step).build();
    }

    private static void assertCode(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call).isInstanceOfSatisfying(AppException.class,
                e -> org.assertj.core.api.Assertions.assertThat(e.getErrorCode()).isEqualTo(expected));
    }
}
