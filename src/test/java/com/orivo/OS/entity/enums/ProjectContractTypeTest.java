package com.orivo.OS.entity.enums;

import com.orivo.OS.entity.Project;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link ProjectContractType} capabilities and {@link Project#isContinuous()} (US-137).
 *
 * @author Claude Code
 */
class ProjectContractTypeTest {

    @ParameterizedTest
    @CsvSource({
            "FIXED_PRICE,   true,  false, true,  true",
            "TIME_MATERIAL, false, false, true,  true",
            "RETAINER,      false, false, true,  true",
            "CONTINUOUS,    true,  true,  false, false"})
    void capabilities(ProjectContractType type, boolean available, boolean continuous, boolean handover,
                      boolean changeRequests) {
        assertThat(type.isAvailable()).isEqualTo(available);
        assertThat(type.isContinuous()).isEqualTo(continuous);
        assertThat(type.hasHandover()).isEqualTo(handover);
        assertThat(type.allowsChangeRequests()).isEqualTo(changeRequests);
    }

    @Test
    void orDefault_nullIsFixedPrice() {
        assertThat(ProjectContractType.orDefault(null)).isEqualTo(ProjectContractType.FIXED_PRICE);
    }

    @ParameterizedTest
    @EnumSource(ProjectContractType.class)
    void orDefault_keepsASetType(ProjectContractType type) {
        assertThat(ProjectContractType.orDefault(type)).isEqualTo(type);
    }

    @Test
    void project_isContinuous_onlyForTheContinuousType() {
        assertThat(Project.builder().contractType(ProjectContractType.CONTINUOUS).build().isContinuous()).isTrue();
        assertThat(Project.builder().contractType(ProjectContractType.FIXED_PRICE).build().isContinuous()).isFalse();
        assertThat(Project.builder().contractType(null).build().isContinuous()).isFalse();
    }
}
