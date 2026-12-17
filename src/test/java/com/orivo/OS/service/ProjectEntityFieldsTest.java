package com.orivo.OS.service;

import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * Unit tests for {@link ProjectEntityFields}.
 *
 * @author Claude Code
 */
class ProjectEntityFieldsTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void normalizeUserPosition_missingOrBlank_returnsNull(String raw) {
        assertThat(ProjectEntityFields.normalizeUserPosition(raw)).isNull();
    }

    @Test
    void normalizeUserPosition_trims() {
        assertThat(ProjectEntityFields.normalizeUserPosition("  Managing Director ")).isEqualTo("Managing Director");
    }

    @Test
    void normalizeUserPosition_maxLengthAfterTrim_isAccepted() {
        String max = "a".repeat(255);

        assertThat(ProjectEntityFields.normalizeUserPosition("  " + max + "  ")).isEqualTo(max);
    }

    @Test
    void normalizeUserPosition_overMaxLength_throwsFieldError() {
        FieldValidationException ex = catchThrowableOfType(FieldValidationException.class,
                () -> ProjectEntityFields.normalizeUserPosition("a".repeat(256)));

        assertThat(ex).isNotNull();
        assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(ex.getFieldErrors()).containsOnlyKeys("entityUserPosition");
        assertThat(ex.getFieldErrors().get("entityUserPosition")).isEqualTo("must be at most 255 characters");
    }
}
