package com.orivo.OS.service;

import com.orivo.OS.entity.ProjectLinks;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of the "null keeps, blank clears" rules (BUG-021): {@link ClearableText} and
 * {@link ProjectLinks#merge}.
 *
 * @author Claude Code
 */
class ClearableTextTest {

    @Test
    void apply_nullKeeps_blankClears_valueIsStoredAsSent() {
        assertThat(ClearableText.apply(null, "old")).isEqualTo("old");
        assertThat(ClearableText.apply("", "old")).isNull();
        assertThat(ClearableText.apply(" \n ", "old")).isNull();
        assertThat(ClearableText.apply(" new ", "old")).isEqualTo(" new ");
    }

    @Test
    void changes_treatsBlankAndNullStoredValuesAsEmpty() {
        assertThat(ClearableText.changes(null, "old")).isFalse();
        assertThat(ClearableText.changes("", null)).isFalse();
        assertThat(ClearableText.changes("", " ")).isFalse();
        assertThat(ClearableText.changes("old", "old")).isFalse();
        assertThat(ClearableText.changes("", "old")).isTrue();
        assertThat(ClearableText.changes("new", null)).isTrue();
        assertThat(ClearableText.changes("new", "old")).isTrue();
    }

    @Test
    void linksMerge_blankClearsEachKey_nullKeeps() {
        ProjectLinks current = ProjectLinks.builder().designLink("d").documentsLink("doc").repoLink("r")
                .meetingLink("m").boardLink("b").build();

        ProjectLinks cleared = current.merge(ProjectLinks.builder().designLink("").documentsLink(" ").repoLink("")
                .meetingLink("").boardLink("").build());
        ProjectLinks kept = current.merge(new ProjectLinks());

        assertThat(cleared).usingRecursiveComparison().isEqualTo(new ProjectLinks());
        assertThat(kept).usingRecursiveComparison().isEqualTo(current);
        assertThat(current.getDesignLink()).isEqualTo("d");
    }
}
