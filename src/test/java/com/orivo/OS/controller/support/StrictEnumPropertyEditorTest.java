package com.orivo.OS.controller.support;

import com.orivo.OS.entity.enums.ProjectStage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link StrictEnumPropertyEditor}.
 *
 * @author Claude Code
 */
class StrictEnumPropertyEditorTest {

    private final StrictEnumPropertyEditor<ProjectStage> editor = new StrictEnumPropertyEditor<>(ProjectStage.class);

    @ParameterizedTest
    @EnumSource(ProjectStage.class)
    void setAsText_exactName_bindsConstant(ProjectStage stage) {
        editor.setAsText(stage.name());

        assertThat(editor.getValue()).isEqualTo(stage);
    }

    @ParameterizedTest
    @NullAndEmptySource
    void setAsText_nullOrEmpty_throws(String text) {
        assertThatThrownBy(() -> editor.setAsText(text)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"SIGN_OFF", "build", "Build", " BUILD", "BUILD ", " "})
    void setAsText_unknownCaseOrWhitespace_throws(String text) {
        assertThatThrownBy(() -> editor.setAsText(text)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void getAsText_returnsConstantNameOrEmpty() {
        assertThat(editor.getAsText()).isEmpty();
        editor.setValue(ProjectStage.CONFIRM);
        assertThat(editor.getAsText()).isEqualTo("CONFIRM");
    }

    @Test
    void constructor_nullType_throws() {
        assertThatThrownBy(() -> new StrictEnumPropertyEditor<ProjectStage>(null))
                .isInstanceOf(NullPointerException.class);
    }
}
