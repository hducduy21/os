package com.orivo.OS.service;

import com.orivo.OS.entity.enums.EntityType;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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

    @ParameterizedTest
    @EnumSource(value = EntityType.class, mode = EnumSource.Mode.EXCLUDE, names = "individual")
    void requireAddressForType_nonIndividualWithoutAddress_throwsFieldError(EntityType type) {
        for (String address : new String[]{null, "", "   "}) {
            FieldValidationException ex = catchThrowableOfType(FieldValidationException.class,
                    () -> ProjectEntityFields.requireAddressForType(type, address));

            assertThat(ex).isNotNull();
            assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
            assertThat(ex.getFieldErrors()).containsOnlyKeys("entityAddress");
        }
    }

    @ParameterizedTest
    @EnumSource(EntityType.class)
    void requireAddressForType_withAddress_passes(EntityType type) {
        ProjectEntityFields.requireAddressForType(type, "1 Street");
    }

    @Test
    void requireAddressForType_individualOrNoType_addressOptional() {
        ProjectEntityFields.requireAddressForType(EntityType.individual, null);
        ProjectEntityFields.requireAddressForType(EntityType.individual, "  ");
        ProjectEntityFields.requireAddressForType(null, null);
    }

    @Test
    void positionForType_individual_isNull() {
        assertThat(ProjectEntityFields.positionForType(EntityType.individual, "Director")).isNull();
    }

    @Test
    void positionForType_otherTypeOrNull_keepsValue() {
        assertThat(ProjectEntityFields.positionForType(EntityType.small, "Director")).isEqualTo("Director");
        assertThat(ProjectEntityFields.positionForType(null, "Director")).isEqualTo("Director");
        assertThat(ProjectEntityFields.positionForType(EntityType.small, null)).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", "\t"})
    void blankToNull_blank_returnsNull(String raw) {
        assertThat(ProjectEntityFields.blankToNull(raw)).isNull();
    }

    @Test
    void blankToNull_trimsValue() {
        assertThat(ProjectEntityFields.blankToNull(" +84901234567 ")).isEqualTo("+84901234567");
    }
}
