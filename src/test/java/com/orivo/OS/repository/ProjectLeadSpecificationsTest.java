package com.orivo.OS.repository;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of the LIKE escaping of {@link ProjectLeadSpecifications}.
 *
 * @author Claude Code
 */
class ProjectLeadSpecificationsTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "shop|%shop%",
            "50%|%50\\%%",
            "a_b|%a\\_b%",
            "a\\b|%a\\\\b%",
            "\\%|%\\\\\\%%"
    })
    void containsPattern_escapesWildcards(String text, String expected) {
        assertThat(ProjectLeadSpecifications.containsPattern(text)).isEqualTo(expected);
    }
}
