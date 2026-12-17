package com.orivo.OS.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests of {@link SignOverlay}.
 *
 * @author Claude Code
 */
class SignOverlayTest {

    private static final byte[] PNG = {1, 2};

    @Test
    void tokens_imageFirstWithoutDuplicates() {
        assertThat(SignOverlay.image(PNG, "a").tokens()).containsExactly("a");
        assertThat(new SignOverlay(PNG, "a", new SignOverlay.TextOverlay("b", "x")).tokens())
                .containsExactly("a", "b");
        assertThat(new SignOverlay(PNG, "a", new SignOverlay.TextOverlay("a", "x")).tokens())
                .containsExactly("a");
    }

    @Test
    void missingParts_areRejected() {
        assertThatThrownBy(() -> SignOverlay.image(null, "a")).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> SignOverlay.image(PNG, " ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SignOverlay.image(PNG, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SignOverlay.TextOverlay("", "x")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SignOverlay.TextOverlay(null, "x")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SignOverlay.TextOverlay("a", null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void equality_comparesImageContent() {
        SignOverlay one = SignOverlay.image(new byte[]{1, 2}, "a");

        assertThat(one).isEqualTo(SignOverlay.image(new byte[]{1, 2}, "a")).hasSameHashCodeAs(
                SignOverlay.image(new byte[]{1, 2}, "a"));
        assertThat(one).isNotEqualTo(SignOverlay.image(new byte[]{9}, "a"));
        assertThat(one.toString()).contains("2 bytes");
    }
}
