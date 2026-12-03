package com.fis.OS.service;

import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/**
 * Finds hidden text placeholders (e.g. {@code cus_sign_place}, {@code fis_sign_place}) in a PDF
 * with PDFBox. Only the first match is returned; the placeholder must be one unbroken string on
 * a single line of the PDF.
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
     * Searches the PDF for the first occurrence of {@code placeholder}.
     *
     * @param pdf         the PDF bytes
     * @param placeholder the exact text to search for
     * @return the first position, or empty if the text does not occur
     * @throws IOException if the bytes are not a readable PDF
     */
    public Optional<PlaceholderPosition> findFirst(byte[] pdf, String placeholder) throws IOException {
        log.info("findFirst - start: placeholder={}", placeholder);
        try (PDDocument document = Loader.loadPDF(pdf)) {
            FirstMatchStripper stripper = new FirstMatchStripper(placeholder);
            stripper.setSortByPosition(true);
            stripper.getText(document);
            log.info("findFirst - end: found={}", stripper.match != null);
            return Optional.ofNullable(stripper.match);
        }
    }

    /**
     * Text stripper that records the first text chunk containing the placeholder.
     */
    private static final class FirstMatchStripper extends PDFTextStripper {

        private final String placeholder;
        private PlaceholderPosition match;

        private FirstMatchStripper(String placeholder) {
            this.placeholder = placeholder;
        }

        @Override
        protected void writeString(String text, List<TextPosition> textPositions) throws IOException {
            if (match == null) {
                int index = text.indexOf(placeholder);
                if (index >= 0 && index + placeholder.length() <= textPositions.size()) {
                    match = toPosition(textPositions.get(index),
                            textPositions.get(index + placeholder.length() - 1));
                }
            }
            super.writeString(text, textPositions);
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
