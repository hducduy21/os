package com.orivo.OS.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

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
    void findFirstToken_returnsPositionInPdfUserSpace() throws IOException {
        byte[] pdf = pdf(new Line(100, 200, "cus_sign_place"));

        var position = locator.findFirstToken(pdf, "cus_sign_place").orElseThrow();

        assertThat(position.pageIndex()).isZero();
        assertThat(position.x()).isCloseTo(100f, within(0.5f));
        assertThat(position.y()).isCloseTo(200f, within(0.5f));
        assertThat(position.width()).isPositive();
        assertThat(position.height()).isPositive();
    }

    @Test
    void findFirstToken_placeholderInsideALine_startsAtThePlaceholder() throws IOException {
        byte[] pdf = pdf(new Line(100, 200, "Sign: orivo_sign_place"));

        var position = locator.findFirstToken(pdf, "orivo_sign_place").orElseThrow();

        assertThat(position.x()).isGreaterThan(110f);
    }

    @Test
    void findFirstToken_severalPages_returnsTheFirstMatchOnly() throws IOException {
        byte[] pdf = pdf(new Line[]{new Line(50, 700, "intro")},
                new Line[]{new Line(60, 500, "cus_sign_place")},
                new Line[]{new Line(70, 300, "cus_sign_place")});

        var position = locator.findFirstToken(pdf, "cus_sign_place").orElseThrow();

        assertThat(position.pageIndex()).isEqualTo(1);
        assertThat(position.x()).isCloseTo(60f, within(0.5f));
    }

    @Test
    void findFirstToken_absentText_isEmpty() throws IOException {
        assertThat(locator.findFirstToken(pdf(new Line(100, 200, "nothing here")), "cus_sign_place")).isEmpty();
    }

    @Test
    void findFirstToken_notAPdf_throwsIOException() {
        assertThatThrownBy(() -> locator.findFirstToken(new byte[]{1, 2, 3}, "cus_sign_place"))
                .isInstanceOf(IOException.class);
    }

    @Test
    void findFirstToken_signPlace_ignoresLongerTokensInAnyOrder() throws IOException {
        String[][] orders = {
                {"cus_sign_place", "orivo_sign_place", "sign_place"},
                {"cus_sign_place", "sign_place", "orivo_sign_place"},
                {"sign_place", "cus_sign_place", "orivo_sign_place"}};
        for (String[] order : orders) {
            byte[] pdf = pdf(new Line[]{new Line(50, 700, order[0]), new Line(50, 600, order[1]),
                    new Line(50, 500, order[2])});
            for (int i = 0; i < order.length; i++) {
                assertThat(locator.findFirstToken(pdf, order[i]).orElseThrow().y())
                        .as(order[i]).isCloseTo(700f - 100 * i, within(0.5f));
            }
        }
    }

    @Test
    void findFirstToken_onlyInsideLongerWords_isEmpty() throws IOException {
        byte[] pdf = pdf(new Line(50, 700, "cus_sign_place orivo_sign_place sign_places xsign_place sign_place2"));

        assertThat(locator.findFirstToken(pdf, "sign_place")).isEmpty();
    }

    @Test
    void findFirstToken_repeatedToken_returnsTheFirstInReadingOrder() throws IOException {
        // written bottom first: position order, not content order, decides
        byte[] pdf = pdf(new Line[]{new Line(80, 300, "sign_place"), new Line(60, 600, "sign_place")});

        var position = locator.findFirstToken(pdf, "sign_place").orElseThrow();

        assertThat(position.x()).isCloseTo(60f, within(0.5f));
        assertThat(position.y()).isCloseTo(600f, within(0.5f));
    }

    @Test
    void findFirstTokens_returnsOnlyTheTokensFound() throws IOException {
        byte[] pdf = pdf(new Line[]{new Line(50, 700, "cus_sign_place"), new Line(50, 600, "sign_place")});

        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertThat(locator.findFirstTokens(document,
                    List.of("cus_sign_place", "orivo_sign_place", "sign_place")))
                    .containsOnlyKeys("cus_sign_place", "sign_place");
        }
    }

    @Test
    void indexOfWholeToken_boundaries() {
        assertThat(PdfPlaceholderLocator.indexOfWholeToken("sign_place", "sign_place")).isZero();
        assertThat(PdfPlaceholderLocator.indexOfWholeToken("(sign_place).", "sign_place")).isEqualTo(1);
        assertThat(PdfPlaceholderLocator.indexOfWholeToken("cus_sign_place, sign_place", "sign_place"))
                .isEqualTo(16);
        for (String inside : List.of("_sign_place", "Asign_place", "9sign_place", "sign_place_",
                "sign_placez", "sign_placeZ", "sign_place0", "", "sign_plac")) {
            assertThat(PdfPlaceholderLocator.indexOfWholeToken(inside, "sign_place")).as(inside).isEqualTo(-1);
        }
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
