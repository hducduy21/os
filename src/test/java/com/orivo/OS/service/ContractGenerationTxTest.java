package com.orivo.OS.service;

import com.orivo.OS.entity.enums.ProjectStep;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link ContractGenerationTx#isGeneratable}.
 *
 * @author Claude Code
 */
class ContractGenerationTxTest {

    @ParameterizedTest
    @NullSource
    @EnumSource(ProjectStep.class)
    void isGeneratable_dependsOnStepAndRecordFile(ProjectStep step) {
        boolean always = step == ProjectStep.CONFIRM_PRICE_CONFIRMED
                || step == ProjectStep.CONFIRM_CONTRACT_GENERATING;
        boolean legacy = step == ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN;

        assertThat(ContractGenerationTx.isGeneratable(step, false)).isEqualTo(always || legacy);
        assertThat(ContractGenerationTx.isGeneratable(step, true)).isEqualTo(always);
    }
}
