package com.orivo.OS.service;

import com.orivo.OS.entity.FeatureSpec;
import com.orivo.OS.entity.NonFunctionalRequirement;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * Unit tests for {@link ProjectSpecs} (US-34).
 *
 * @author Claude Code
 */
class ProjectSpecsTest {

    private static final String MULTI_LINE = "  Dòng một: đăng nhập\n\n\t- Dòng hai: thanh toán  \r\n";

    @Test
    void normalize_bothNull_keepsBothNull() {
        ProjectSpecs.Normalized result = ProjectSpecs.normalize(null, null);

        assertThat(result.featureSpecs()).isNull();
        assertThat(result.nonFunctional()).isNull();
    }

    @Test
    void normalize_emptyLists_stayEmptyNotNull() {
        ProjectSpecs.Normalized result = ProjectSpecs.normalize(List.of(), List.of());

        assertThat(result.featureSpecs()).isEmpty();
        assertThat(result.nonFunctional()).isEmpty();
    }

    @Test
    void normalize_trimsTitlesKeepsOrderAndText() {
        ProjectSpecs.Normalized result = ProjectSpecs.normalize(
                List.of(new FeatureSpec("  B  ", MULTI_LINE, null), new FeatureSpec("A", null, MULTI_LINE)),
                List.of(new NonFunctionalRequirement(" Hiệu năng ", MULTI_LINE, MULTI_LINE),
                        new NonFunctionalRequirement("A", null, null)));

        assertThat(result.featureSpecs()).containsExactly(
                new FeatureSpec("B", MULTI_LINE, null), new FeatureSpec("A", null, MULTI_LINE));
        assertThat(result.nonFunctional()).containsExactly(
                new NonFunctionalRequirement("Hiệu năng", MULTI_LINE, MULTI_LINE),
                new NonFunctionalRequirement("A", null, null));
    }

    @Test
    void normalize_fiftyEntries_accepted() {
        ProjectSpecs.Normalized result = ProjectSpecs.normalize(features(50), requirements(50));

        assertThat(result.featureSpecs()).hasSize(50);
        assertThat(result.nonFunctional()).hasSize(50);
    }

    @Test
    void normalize_fiftyOneEntries_rejectedForEachList() {
        assertThat(errorsOf(features(51), requirements(51))).containsOnlyKeys("featureSpecs", "nonFunctional");
    }

    @Test
    void normalize_titleOf255AfterTrim_accepted() {
        String title = "a".repeat(255);

        ProjectSpecs.Normalized result = ProjectSpecs.normalize(
                List.of(new FeatureSpec("  " + title + "  ", null, null)),
                List.of(new NonFunctionalRequirement(title, null, null)));

        assertThat(result.featureSpecs().get(0).getName()).isEqualTo(title);
        assertThat(result.nonFunctional().get(0).getItem()).isEqualTo(title);
    }

    @Test
    void normalize_titleOf256_rejected() {
        String title = "a".repeat(256);

        assertThat(errorsOf(List.of(new FeatureSpec(title, null, null)),
                List.of(new NonFunctionalRequirement(title, null, null))))
                .containsOnlyKeys("featureSpecs[0].name", "nonFunctional[0].item");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "\n\t"})
    void normalize_blankTitle_rejected(String title) {
        assertThat(errorsOf(List.of(new FeatureSpec(title, "x", "y")),
                List.of(new NonFunctionalRequirement(title, "x", "y"))))
                .containsOnlyKeys("featureSpecs[0].name", "nonFunctional[0].item")
                .containsEntry("featureSpecs[0].name", "must not be blank");
    }

    @Test
    void normalize_textOf5000_accepted() {
        String text = "a".repeat(5000);

        ProjectSpecs.Normalized result = ProjectSpecs.normalize(
                List.of(new FeatureSpec("n", text, text)),
                List.of(new NonFunctionalRequirement("i", text, text)));

        assertThat(result.featureSpecs().get(0).getAcceptance()).isEqualTo(text);
        assertThat(result.nonFunctional().get(0).getTestMethod()).isEqualTo(text);
    }

    @Test
    void normalize_textOf5001_rejectedPerField() {
        String text = "a".repeat(5001);

        assertThat(errorsOf(List.of(new FeatureSpec("n", text, text)),
                List.of(new NonFunctionalRequirement("i", text, text))))
                .containsOnlyKeys("featureSpecs[0].description", "featureSpecs[0].acceptance",
                        "nonFunctional[0].requirement", "nonFunctional[0].testMethod");
    }

    @Test
    void normalize_nullEntriesAndLaterErrors_allReportedWithIndexes() {
        assertThat(errorsOf(
                Arrays.asList(new FeatureSpec("ok", null, null), null, new FeatureSpec(" ", null, null)),
                Collections.singletonList(null)))
                .containsOnlyKeys("featureSpecs[1]", "featureSpecs[2].name", "nonFunctional[0]");
    }

    private static Map<String, String> errorsOf(List<FeatureSpec> specs, List<NonFunctionalRequirement> nfrs) {
        FieldValidationException ex = catchThrowableOfType(FieldValidationException.class,
                () -> ProjectSpecs.normalize(specs, nfrs));
        assertThat(ex).isNotNull();
        assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.INVALID_PROJECT_SPECS);
        return ex.getFieldErrors();
    }

    private static List<FeatureSpec> features(int count) {
        return IntStream.range(0, count).mapToObj(i -> new FeatureSpec("f" + i, null, null)).toList();
    }

    private static List<NonFunctionalRequirement> requirements(int count) {
        return IntStream.range(0, count).mapToObj(i -> new NonFunctionalRequirement("n" + i, null, null)).toList();
    }
}
