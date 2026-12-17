package com.orivo.OS.dto.request;

import com.orivo.OS.entity.enums.EntityType;
import com.orivo.OS.entity.enums.ProjectTimeline;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * JSON binding of the clearable fields of {@link UpdateProjectRequest} (BUG-021).
 *
 * @author Claude Code
 */
class UpdateProjectRequestBindingTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"entityType\":null,\"timeline\":null,\"budget\":null,\"dueDate\":null}"})
    void absentOrNull_keeps(String json) {
        UpdateProjectRequest request = read(json);

        assertThat(request.getEntityType()).isNull();
        assertThat(request.getTimeline()).isNull();
        assertThat(request.getBudget()).isNull();
        assertThat(request.getDueDate()).isNull();
        assertThat(request.isEntityTypeCleared()).isFalse();
        assertThat(request.isTimelineCleared()).isFalse();
        assertThat(request.isBudgetCleared()).isFalse();
        assertThat(request.isDueDateCleared()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void blank_setsTheClearFlags(String blank) {
        UpdateProjectRequest request = read("{\"entityType\":\"%1$s\",\"timeline\":\"%1$s\",\"budget\":\"%1$s\","
                .formatted(blank) + "\"dueDate\":\"%1$s\",\"description\":\"%1$s\"}".formatted(blank));

        assertThat(request.isEntityTypeCleared()).isTrue();
        assertThat(request.isTimelineCleared()).isTrue();
        assertThat(request.isBudgetCleared()).isTrue();
        assertThat(request.isDueDateCleared()).isTrue();
        assertThat(request.getEntityType()).isNull();
        assertThat(request.getTimeline()).isNull();
        assertThat(request.getBudget()).isNull();
        assertThat(request.getDueDate()).isNull();
        assertThat(request.getDescription()).isEqualTo(blank);
    }

    @Test
    void values_areParsed() {
        UpdateProjectRequest request = read("{\"entityType\":\"small\",\"timeline\":\"ORIVO_ESTIMATE\","
                + "\"budget\":1500.5,\"dueDate\":\"2027-01-02\"}");

        assertThat(request.getEntityType()).isEqualTo(EntityType.small);
        assertThat(request.getTimeline()).isEqualTo(ProjectTimeline.ORIVO_ESTIMATE);
        assertThat(request.getBudget()).isEqualByComparingTo("1500.5");
        assertThat(request.getDueDate()).isEqualTo(LocalDate.of(2027, 1, 2));
        assertThat(request.isBudgetCleared()).isFalse();
    }

    @Test
    void budget_acceptsIntegersAndNumericStrings() {
        assertThat(read("{\"budget\":5000}").getBudget()).isEqualByComparingTo("5000");
        assertThat(read("{\"budget\":\" 12.30 \"}").getBudget()).isEqualByComparingTo("12.3");
        assertThat(read("{\"budget\":123456789012345678901234567890}").getBudget())
                .isEqualByComparingTo("123456789012345678901234567890");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"entityType\":\"SMALL_\"}", "{\"entityType\":1}",
            "{\"timeline\":\"orivo_estimate\"}", "{\"timeline\":true}",
            "{\"budget\":\"abc\"}", "{\"budget\":true}", "{\"budget\":[1]}",
            "{\"dueDate\":\"02/01/2027\"}", "{\"dueDate\":20270102}"})
    void invalidValue_isUnreadable(String json) {
        assertThatThrownBy(() -> read(json)).isInstanceOf(tools.jackson.core.JacksonException.class);
    }

    @Test
    void typedSetters_resetTheClearFlags() {
        UpdateProjectRequest request = read(
                "{\"entityType\":\"\",\"timeline\":\"\",\"budget\":\"\",\"dueDate\":\"\"}");

        request.setEntityType(EntityType.small);
        request.setTimeline(ProjectTimeline.ORIVO_ESTIMATE);
        request.setBudget(BigDecimal.ONE);
        request.setDueDate(LocalDate.of(2027, 1, 1));

        assertThat(request.isEntityTypeCleared()).isFalse();
        assertThat(request.isTimelineCleared()).isFalse();
        assertThat(request.isBudgetCleared()).isFalse();
        assertThat(request.isDueDateCleared()).isFalse();
    }

    private UpdateProjectRequest read(String json) {
        return mapper.readValue(json, UpdateProjectRequest.class);
    }
}
