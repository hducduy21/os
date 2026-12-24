package com.orivo.OS.service;

import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests of {@link ContractNumbering}.
 *
 * @author Claude Code
 */
class ContractNumberingTest {

    @ParameterizedTest
    @CsvSource({"1,FP-2026-0001", "42,FP-2026-0042", "9999,FP-2026-9999", "10000,FP-2026-10000"})
    void format_padsSequenceToAtLeastFourDigits(int seq, String expected) {
        assertThat(ContractNumbering.format(ProjectContractType.FIXED_PRICE, 2026, seq)).isEqualTo(expected);
    }

    @ParameterizedTest
    @NullSource
    @EnumSource(value = ProjectContractType.class, names = "FIXED_PRICE")
    void resolveType_nullOrFixedPrice_isFixedPriceWithFpPrefix(ProjectContractType input) {
        ProjectContractType resolved = ContractNumbering.resolveType(input);

        assertThat(resolved).isEqualTo(ProjectContractType.FIXED_PRICE);
        assertThat(ContractNumbering.prefixOf(resolved)).isEqualTo("FP");
    }

    @Test
    void resolveTypeAndPrefix_continuous_usesCdPrefix() {
        ProjectContractType resolved = ContractNumbering.resolveType(ProjectContractType.CONTINUOUS);

        assertThat(resolved).isEqualTo(ProjectContractType.CONTINUOUS);
        assertThat(ContractNumbering.prefixOf(resolved)).isEqualTo("CD");
    }

    @ParameterizedTest
    @CsvSource({"1,CD-2026-0001", "9999,CD-2026-9999", "10000,CD-2026-10000"})
    void format_continuous_padsSequence(int seq, String expected) {
        assertThat(ContractNumbering.format(ProjectContractType.CONTINUOUS, 2026, seq)).isEqualTo(expected);
    }

    @ParameterizedTest
    @EnumSource(value = ProjectContractType.class, names = {"TIME_MATERIAL", "RETAINER"})
    void resolveTypeAndPrefix_unavailableTypes_throwInvalidContractType(ProjectContractType type) {
        assertThatThrownBy(() -> ContractNumbering.resolveType(type))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_CONTRACT_TYPE));
        assertThatThrownBy(() -> ContractNumbering.prefixOf(type))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_CONTRACT_TYPE));
    }

    @Test
    void format_unsupportedType_throws() {
        assertThatThrownBy(() -> ContractNumbering.format(ProjectContractType.RETAINER, 2026, 1))
                .isInstanceOf(AppException.class);
    }
}
