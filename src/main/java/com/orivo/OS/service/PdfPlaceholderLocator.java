package com.orivo.OS.service;

import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Finds hidden text placeholders (e.g. {@code cus_sign_place}, {@code orivo_sign_place},
 * {@code sign_place}) in a PDF with PDFBox.
 * <p>
 * Matching is whole-token (SD-epic-3 §20.2): an occurrence counts only if the character before and
 * the character after it are not {@code [A-Za-z0-9_]} (or it touches the chunk boundary), so
 * {@code sign_place} never matches inside {@code cus_sign_place}/{@code orivo_sign_place}. Text is
 * read with {@code setSortByPosition(true)}; the first accepted occurrence in reading order wins.
 * The placeholder must be one unbroken string on a single line of the PDF.
 *
 * @author Claude Code
 */
@Slf4j
@Component
public class PdfPlaceholderLocator {

    /**
     * Position of a placeholder in PDF user space (origin bottom-left of the page).
     *
     * @param pageIndex zero-based page index
     * @param x         left edge of the placeholder text
     * @param y         baseline of the placeholder text, measured from the page bottom
     * @param width     width of the placeholder text
     * @param height    glyph height of the placeholder text
     */
    public record PlaceholderPosition(int pageIndex, float x, float y, float width, float height) {
    }

    /**
     * Searches the PDF for the first whole-token occurrence of {@code token}.
     *
     * @param pdf   the PDF bytes
     * @param token the exact token to search for
     * @return the first position, or empty if the token does not occur as a whole token
     * @throws IOException if the bytes are not a readable PDF
     */
    public Optional<PlaceholderPosition> findFirstToken(byte[] pdf, String token) throws IOException {
        log.info("findFirstToken - start: token={}", token);
        try (PDDocument document = Loader.loadPDF(pdf)) {
            Optional<PlaceholderPosition> position = Optional.ofNullable(
                    findFirstTokens(document, List.of(token)).get(token));
            log.info("findFirstToken - end: token={}, found={}", token, position.isPresent());
            return position;
        }
    }

    /**
     * Searches an already loaded document for the first whole-token occurrence of every token in
     * one text pass. The document is only read, never modified.
     *
     * @param document the loaded PDF
     * @param tokens   the tokens to search for (non-blank)
     * @return a map token -> first position; tokens that were not found are absent
     * @throws IOException if the text of the document cannot be extracted
     */
    public Map<String, PlaceholderPosition> findFirstTokens(PDDocument document, Collection<String> tokens)
            throws IOException {
        log.info("findFirstTokens - start: tokens={}", tokens);
        TokenStripper stripper = new TokenStripper(tokens);
        stripper.setSortByPosition(true);
        stripper.getText(document);
        log.info("findFirstTokens - end: found={}", stripper.matches.keySet());
        return stripper.matches;
    }

    /**
     * Searches the PDF for the first occurrence of {@code placeholder}.
     *
     * @param pdf         the PDF bytes
     * @param placeholder the exact text to search for
     * @return the first position, or empty if the text does not occur
     * @throws IOException if the bytes are not a readable PDF
     * @deprecated use {@link #findFirstToken(byte[], String)}; this delegates to it (whole-token match)
     */
    @Deprecated
    public Optional<PlaceholderPosition> findFirst(byte[] pdf, String placeholder) throws IOException {
        return findFirstToken(pdf, placeholder);
    }

    /**
     * Returns the index of the first whole-token occurrence of {@code token} in {@code text}, or
     * {@code -1}.
     *
     * @param text  the text chunk
     * @param token the token
     * @return the start index of the first whole-token occurrence, or -1
     */
    static int indexOfWholeToken(String text, String token) {
        int index = text.indexOf(token);
        while (index >= 0) {
            int end = index + token.length();
            boolean startOk = index == 0 || !isTokenChar(text.charAt(index - 1));
            boolean endOk = end == text.length() || !isTokenChar(text.charAt(end));
            if (startOk && endOk) {
                return index;
            }
            index = text.indexOf(token, index + 1);
        }
        return -1;
    }

    private static boolean isTokenChar(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_';
    }

    /**
     * Text stripper that records the first whole-token match of each requested token.
     */
    private static final class TokenStripper extends PDFTextStripper {

        private final Set<String> pending;
        private final Map<String, PlaceholderPosition> matches = new LinkedHashMap<>();

        private TokenStripper(Collection<String> tokens) {
            this.pending = new LinkedHashSet<>(tokens);
        }

        @Override
        protected void writeString(String text, List<TextPosition> textPositions) throws IOException {
            if (!pending.isEmpty()) {
                matchChunk(textPositions);
            }
            super.writeString(text, textPositions);
        }

        /**
         * Rebuilds the chunk text from its glyphs so every character index maps to a glyph
         * (a glyph may carry more than one character, e.g. a ligature).
         */
        private void matchChunk(List<TextPosition> textPositions) {
            StringBuilder chunk = new StringBuilder();
            List<Integer> glyphOfChar = new ArrayList<>();
            for (int i = 0; i < textPositions.size(); i++) {
                String unicode = textPositions.get(i).getUnicode();
                if (unicode == null) {
                    continue;
                }
                chunk.append(unicode);
                for (int c = 0; c < unicode.length(); c++) {
                    glyphOfChar.add(i);
                }
            }
            String text = chunk.toString();
            for (String token : new ArrayList<>(pending)) {
                int index = indexOfWholeToken(text, token);
                if (index >= 0) {
                    TextPosition first = textPositions.get(glyphOfChar.get(index));
                    TextPosition last = textPositions.get(glyphOfChar.get(index + token.length() - 1));
                    matches.put(token, toPosition(first, last));
                    pending.remove(token);
                }
            }
        }

        private PlaceholderPosition toPosition(TextPosition first, TextPosition last) {
            PDRectangle box = getCurrentPage().getCropBox();
            float x = box.getLowerLeftX() + first.getXDirAdj();
            float y = box.getUpperRightY() - first.getYDirAdj();
            float width = last.getXDirAdj() + last.getWidthDirAdj() - first.getXDirAdj();
            return new PlaceholderPosition(getCurrentPageNo() - 1, x, y, width, first.getHeightDir());
        }
    }
}
