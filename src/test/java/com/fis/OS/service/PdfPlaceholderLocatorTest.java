package com.fis.OS.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/**
 * Unit tests of {@link PdfPlaceholderLocator} on PDFs built in memory.
 *
 * @author Claude Code
 */
class PdfPlaceholderLocatorTest {

    private final PdfPlaceholderLocator locator = new PdfPlaceholderLocator();

    @Test
    void findFirst_returnsPositionInPdfUserSpace() throws IOException {
        byte[] pdf = pdf(new Line(100, 200, "cus_sign_place"));

        var position = locator.findFirst(pdf, "cus_sign_place").orElseThrow();

        assertThat(position.pageIndex()).isZero();
        assertThat(position.x()).isCloseTo(100f, within(0.5f));
        assertThat(position.y()).isCloseTo(200f, within(0.5f));
        assertThat(position.width()).isPositive();
        assertThat(position.height()).isPositive();
    }

    @Test
    void findFirst_placeholderInsideALine_startsAtThePlaceholder() throws IOException {
        byte[] pdf = pdf(new Line(100, 200, "Sign: fis_sign_place"));

        var position = locator.findFirst(pdf, "fis_sign_place").orElseThrow();

        assertThat(position.x()).isGreaterThan(110f);
    }

    @Test
    void findFirst_severalPages_returnsTheFirstMatchOnly() throws IOException {
        byte[] pdf = pdf(new Line[]{new Line(50, 700, "intro")},
                new Line[]{new Line(60, 500, "cus_sign_place")},
                new Line[]{new Line(70, 300, "cus_sign_place")});

        var position = locator.findFirst(pdf, "cus_sign_place").orElseThrow();

        assertThat(position.pageIndex()).isEqualTo(1);
        assertThat(position.x()).isCloseTo(60f, within(0.5f));
    }

    @Test
    void findFirst_absentText_isEmpty() throws IOException {
        assertThat(locator.findFirst(pdf(new Line(100, 200, "nothing here")), "cus_sign_place")).isEmpty();
    }

    @Test
    void findFirst_notAPdf_throwsIOException() {
        assertThatThrownBy(() -> locator.findFirst(new byte[]{1, 2, 3}, "cus_sign_place"))
                .isInstanceOf(IOException.class);
    }

    private record Line(float x, float y, String text) {
    }

    private static byte[] pdf(Line line) throws IOException {
        return pdf(new Line[]{line});
    }

    private static byte[] pdf(Line[]... pages) throws IOException {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (Line[] lines : pages) {
                PDPage page = new PDPage(PDRectangle.A4);
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    for (Line line : lines) {
                        content.beginText();
                        content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                        content.newLineAtOffset(line.x(), line.y());
                        content.showText(line.text());
                        content.endText();
                    }
                }
            }
            document.save(out);
            return out.toByteArray();
        }
    }
}
