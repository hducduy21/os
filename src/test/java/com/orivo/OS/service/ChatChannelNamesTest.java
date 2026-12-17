package com.orivo.OS.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link ChatChannelNames} (BUG-057): PROJECT channel names always fit VARCHAR(255).
 *
 * @author Claude Code
 */
class ChatChannelNamesTest {

    private static final int PREFIX = ChatChannelNames.PROJECT_PREFIX.length();
    private static final int MAX = ChatChannelNames.MAX_LENGTH;

    @Test
    void forProject_null_isPrefixOnly() {
        assertThat(ChatChannelNames.forProject(null)).isEqualTo("Project: ");
    }

    @Test
    void forProject_shortName_unchanged() {
        assertThat(ChatChannelNames.forProject("Shop")).isEqualTo("Project: Shop");
    }

    @Test
    void forProject_nameFillingExactlyTheLimit_unchanged() {
        String name = "a".repeat(MAX - PREFIX); // 246 chars -> 255 total
        String result = ChatChannelNames.forProject(name);

        assertThat(result).hasSize(MAX).isEqualTo("Project: " + name).doesNotEndWith("…");
    }

    @ParameterizedTest
    @ValueSource(ints = {247, 250, 255, 1000})
    void forProject_tooLong_cutTo255EndingWithEllipsis(int nameLength) {
        String name = "b".repeat(nameLength);
        String result = ChatChannelNames.forProject(name);

        assertThat(result).hasSize(MAX).startsWith("Project: bbb").endsWith("…");
        assertThat(result.substring(0, MAX - 1)).isEqualTo(("Project: " + name).substring(0, MAX - 1));
    }

    @Test
    void forProject_surrogatePairAtCut_notSplit() {
        // high surrogate lands at index 253 (the last kept char before the ellipsis)
        String name = "c".repeat(MAX - 1 - PREFIX - 1) + "😀" + "d".repeat(20);
        String full = "Project: " + name;
        assertThat(Character.isHighSurrogate(full.charAt(MAX - 2))).isTrue();

        String result = ChatChannelNames.forProject(name);

        assertThat(result).hasSize(MAX - 1).endsWith("c…");
        assertNoLoneSurrogate(result);
    }

    @Test
    void forProject_surrogatePairBeforeCut_keptWhole() {
        // pair occupies indexes 252-253: fully before the cut, kept intact
        String name = "c".repeat(MAX - 3 - PREFIX) + "😀" + "d".repeat(20);
        String result = ChatChannelNames.forProject(name);

        assertThat(result).hasSize(MAX).endsWith("😀…");
        assertNoLoneSurrogate(result);
    }

    @Test
    void forProject_manyEmoji_neverSplitsAPair() {
        for (int pad = 0; pad < 4; pad++) {
            String result = ChatChannelNames.forProject("x".repeat(pad) + "😀".repeat(200));
            assertThat(result.length()).isLessThanOrEqualTo(MAX);
            assertThat(result).endsWith("…");
            assertNoLoneSurrogate(result);
        }
    }

    private static void assertNoLoneSurrogate(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isHighSurrogate(c)) {
                assertThat(i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1)))
                        .as("high surrogate at %d is paired", i).isTrue();
                i++;
            } else {
                assertThat(Character.isLowSurrogate(c)).as("lone low surrogate at %d", i).isFalse();
            }
        }
    }
}
