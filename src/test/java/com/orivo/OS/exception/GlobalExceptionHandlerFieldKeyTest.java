package com.orivo.OS.exception;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.support.DefaultMessageSourceResolvable;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link GlobalExceptionHandler#fieldKey(String)} (US-10): list index segments are stripped.
 *
 * @author Claude Code
 */
class GlobalExceptionHandlerFieldKeyTest {

    @Test
    void nullStaysNull() {
        assertThat(GlobalExceptionHandler.fieldKey(null)).isNull();
    }

    @ParameterizedTest
    @CsvSource({
            "features[3],features",
            "features[0],features",
            "features[12],features",
            "name,name",
            "links.designLink,links.designLink",
            "featureSpecs[2].name,featureSpecs.name",
            "a[1].b[2].c,a.b.c",
            "map[key],map"
    })
    void stripsIndexSegments(String in, String expected) {
        assertThat(GlobalExceptionHandler.fieldKey(in)).isEqualTo(expected);
    }

    @Test
    void putFieldError_usesStrippedKeyAndKeepsFirstMessage() {
        Map<String, String> errors = new LinkedHashMap<>();
        GlobalExceptionHandler.putFieldError(errors, "features[1]",
                new DefaultMessageSourceResolvable(new String[]{"Size"}, "first"));
        GlobalExceptionHandler.putFieldError(errors, "features[2]",
                new DefaultMessageSourceResolvable(new String[]{"Size"}, "second"));

        assertThat(errors).containsOnlyKeys("features").containsEntry("features", "first");
    }

    @Test
    void putFieldError_requiredViolationReplacesOtherReason() {
        Map<String, String> errors = new LinkedHashMap<>();
        GlobalExceptionHandler.putFieldError(errors, "features[1]",
                new DefaultMessageSourceResolvable(new String[]{"Size"}, "too long"));
        GlobalExceptionHandler.putFieldError(errors, "features[2]",
                new DefaultMessageSourceResolvable(new String[]{"NotBlank"}, "items must not be blank"));

        assertThat(errors).containsEntry("features", "items must not be blank");
    }
}
