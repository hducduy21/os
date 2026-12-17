package com.orivo.OS.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.Arguments;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link ContractMarkup} (BUG-030).
 *
 * @author Claude Code
 */
class ContractMarkupTest {

    static Stream<Arguments> values() {
        return Stream.of(
                Arguments.of("", ""),
                Arguments.of("Cửa hàng hoa  số 1", "Cửa hàng hoa  số 1"),
                Arguments.of("&", "&amp;"),
                Arguments.of("<", "&lt;"),
                Arguments.of(">", "&gt;"),
                Arguments.of("\"", "&quot;"),
                Arguments.of("'", "&#39;"),
                // existing entities are escaped again, so they print as typed
                Arguments.of("&lt;b&gt;", "&amp;lt;b&amp;gt;"),
                Arguments.of("A<br>B", "A&lt;br&gt;B"),
                Arguments.of("<style forecolor='#FFFFFF'>HIDDEN</style>",
                        "&lt;style forecolor=&#39;#FFFFFF&#39;&gt;HIDDEN&lt;/style&gt;"),
                Arguments.of("a\r\nb", "a<br>b"),
                Arguments.of("a\rb", "a<br>b"),
                Arguments.of("a\nb", "a<br>b"),
                Arguments.of("a\n\nb", "a<br><br>b"),
                Arguments.of("a\r\n\r\nb", "a<br><br>b"),
                Arguments.of("a\n\rb", "a<br><br>b"),
                Arguments.of("\n<a>\n", "<br>&lt;a&gt;<br>"));
    }

    @ParameterizedTest
    @MethodSource("values")
    void escapeHtmlEscapesMarkupAndConvertsLineBreaks(String raw, String expected) {
        assertThat(ContractMarkup.escapeHtml(raw)).isEqualTo(expected);
    }

    @Test
    void escapeHtmlKeepsNull() {
        assertThat(ContractMarkup.escapeHtml(null)).isNull();
    }
}
