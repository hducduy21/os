package com.orivo.OS.service;

import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link DevelopmentDays}.
 *
 * @author Claude Code
 */
class DevelopmentDaysTest {

    @ParameterizedTest
    @ValueSource(strings = {"1", "5", "3650"})
    void parse_wholeNumberInRange_returnsDays(String value) {
        assertThat(DevelopmentDays.parse(new BigDecimal(value))).isEqualTo(Integer.parseInt(value));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"5.5", "5.0", "0", "-1", "3651", "1E+20"})
    void parse_missingFractionalOrOutOfRange_throwsInvalidDevelopmentDays(BigDecimal value) {
        assertThatThrownBy(() -> DevelopmentDays.parse(value))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_DEVELOPMENT_DAYS);
    }

    @Test
    void invalidDevelopmentDays_isBadRequest() {
        assertThat(ErrorCode.INVALID_DEVELOPMENT_DAYS.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
