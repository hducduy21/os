package com.orivo.OS.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * What {@link SignedPdfStore#signAt(String, SignOverlay)} draws on a stored PDF: a signature PNG at
 * the first whole-token match of {@code imageToken} and, optionally, a text at another token
 * (e.g. the place of signing at {@code sign_place}, SD-epic-3 §20.2).
 *
 * @param png         the signature image (PNG bytes), drawn at a fixed size
 * @param imageToken  the placeholder token where the image is anchored (e.g. {@code cus_sign_place})
 * @param textOverlay optional text drawn over another token; {@code null} for none
 * @author Claude Code
 */
public record SignOverlay(byte[] png, String imageToken, TextOverlay textOverlay) {

    /**
     * Validates the required parts.
     *
     * @param png         the signature image
     * @param imageToken  the image token
     * @param textOverlay the optional text overlay
     */
    public SignOverlay {
        Objects.requireNonNull(png, "png");
        if (imageToken == null || imageToken.isBlank()) {
            throw new IllegalArgumentException("imageToken must not be blank");
        }
    }

    /**
     * Creates an overlay with an image only.
     *
     * @param png        the signature image
     * @param imageToken the image token
     * @return the overlay
     */
    public static SignOverlay image(byte[] png, String imageToken) {
        return new SignOverlay(png, imageToken, null);
    }

    /**
     * Returns every token that must be present before anything is drawn (image token first).
     *
     * @return the tokens, without duplicates
     */
    public List<String> tokens() {
        List<String> tokens = new ArrayList<>();
        tokens.add(imageToken);
        if (textOverlay != null && !tokens.contains(textOverlay.token())) {
            tokens.add(textOverlay.token());
        }
        return tokens;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean equals(Object o) {
        return o instanceof SignOverlay other && Arrays.equals(png, other.png)
                && imageToken.equals(other.imageToken) && Objects.equals(textOverlay, other.textOverlay);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int hashCode() {
        return Objects.hash(Arrays.hashCode(png), imageToken, textOverlay);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String toString() {
        return "SignOverlay[png=" + png.length + " bytes, imageToken=" + imageToken
                + ", textOverlay=" + textOverlay + "]";
    }

    /**
     * Text drawn over a placeholder token: the token is covered with a white box, then the text is
     * written in black, left-aligned at the token's x and baseline.
     *
     * @param token the placeholder token (e.g. {@code sign_place})
     * @param text  the text to print (already validated by the caller)
     */
    public record TextOverlay(String token, String text) {

        /**
         * Validates the parts.
         *
         * @param token the token
         * @param text  the text
         */
        public TextOverlay {
            if (token == null || token.isBlank()) {
                throw new IllegalArgumentException("token must not be blank");
            }
            Objects.requireNonNull(text, "text");
        }
    }
}
