package com.orivo.OS.service;

import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.PdfPlaceholderLocator.PlaceholderPosition;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static com.orivo.OS.service.OverlayPdfFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/**
 * Unit tests of {@link PdfOverlayService}.
 *
 * @author Claude Code
 */
class PdfOverlayServiceTest {

    private static final float SCALE = 4f;

    private final PdfOverlayService service = new PdfOverlayService(360, 120, 46);
    private final PdfPlaceholderLocator locator = new PdfPlaceholderLocator();

    @Test
    void canRender_vietnameseYes_cjkAndEmojiNo() {
        assertThat(service.canRender("Đà Nẵng, Thừa Thiên Huế")).isTrue();
        assertThat(service.canRender("東京")).isFalse();
        assertThat(service.canRender("Hanoi 😀")).isFalse();
    }

    @Test
    void missingFont_isSigningFailed() throws IOException {
        PdfOverlayService broken = new PdfOverlayService("fonts/missing.ttf", 360, 120, 46);

        assertError(() -> broken.canRender("Hanoi"), ErrorCode.CONTRACT_SIGNING_FAILED);
        try (PDDocument document = new PDDocument()) {
            assertError(() -> broken.prepareText(document, "Hanoi"), ErrorCode.CONTRACT_SIGNING_FAILED);
        }
    }

    @Test
    void prepareText_shortText_keepsStartSize() throws IOException {
        try (PDDocument document = new PDDocument()) {
            assertThat(service.prepareText(document, "Đà Nẵng").size()).isEqualTo(10.5f);
        }
    }

    @Test
    void prepareText_hundredCharPlace_shrinksToFitTheMaxWidth() throws IOException {
        String place = "Số 12 đường Nguyễn Văn Linh, phường Hải Châu, quận Hải Châu, thành phố Đà Nẵng, Việt Nam, tầng 3 nhà";
        place = place.substring(0, 100);
        try (PDDocument document = new PDDocument()) {
            var prepared = service.prepareText(document, place);

            assertThat(prepared.size()).isBetween(6f, 10f);
            assertThat(prepared.font().getStringWidth(place) / 1000f * prepared.size()).isLessThanOrEqualTo(360f);
            // largest fitting step: half a point more would not fit
            assertThat(prepared.font().getStringWidth(place) / 1000f * (prepared.size() + 0.5f)).isGreaterThan(360f);
        }
    }

    @Test
    void fitFontSize_boundaries() throws IOException {
        try (PDDocument document = new PDDocument()) {
            var font = service.prepareText(document, "Hanoi").font();
            float units = font.getStringWidth("Hanoi");

            assertThat(PdfOverlayService.fitFontSize(font, "Hanoi", units * 10.5f / 1000f + 0.01f)).isEqualTo(10.5f);
            assertThat(PdfOverlayService.fitFontSize(font, "Hanoi", units * 6f / 1000f + 0.01f)).isEqualTo(6f);
            assertThat(PdfOverlayService.fitFontSize(font, "Hanoi", units * 6f / 1000f - 0.01f)).isEqualTo(-1f);
        }
    }

    @Test
    void prepareText_tooWideOrUnprintable_isInvalidSignPlace() throws IOException {
        try (PDDocument document = new PDDocument()) {
            assertError(() -> service.prepareText(document, "W".repeat(100)), ErrorCode.INVALID_SIGN_PLACE);
            assertError(() -> service.prepareText(document, "東京"), ErrorCode.INVALID_SIGN_PLACE);
        }
    }

    @Test
    void availableWidth_isTheSmallerOfMaxWidthAndSpaceToThePageMargin() {
        assertThat(PdfOverlayService.availableWidth(595, 100, 360)).isEqualTo(360f);
        assertThat(PdfOverlayService.availableWidth(595, 215, 360)).isEqualTo(360f);
        assertThat(PdfOverlayService.availableWidth(595, 216, 360)).isEqualTo(359f);
        assertThat(PdfOverlayService.availableWidth(595, 500, 360)).isEqualTo(75f);
        assertThat(PdfOverlayService.availableWidth(595, 575, 360)).isZero();
        assertThat(PdfOverlayService.availableWidth(595, 590, 360)).isZero();
    }

    @Test
    void availableWidthEndingAt_isTheSmallerOfMaxWidthAndSpaceFromTheLeftPageMargin() {
        assertThat(PdfOverlayService.availableWidthEndingAt(0, 500, 360)).isEqualTo(360f);
        assertThat(PdfOverlayService.availableWidthEndingAt(0, 380, 360)).isEqualTo(360f);
        assertThat(PdfOverlayService.availableWidthEndingAt(0, 379, 360)).isEqualTo(359f);
        assertThat(PdfOverlayService.availableWidthEndingAt(0, 85, 360)).isEqualTo(65f);
        assertThat(PdfOverlayService.availableWidthEndingAt(100, 185, 360)).isEqualTo(65f);
        assertThat(PdfOverlayService.availableWidthEndingAt(0, 20, 360)).isZero();
        assertThat(PdfOverlayService.availableWidthEndingAt(0, 5, 360)).isZero();
    }

    @Test
    void rightAlignedX_endsTheTextAtTheTokensRightEdge() {
        PlaceholderPosition at = new PlaceholderPosition(0, 330, 700, 53, 8);

        assertThat(PdfOverlayService.rightAlignedX(at, 100)).isEqualTo(283f);
        assertThat(PdfOverlayService.rightAlignedX(at, 53)).isEqualTo(330f);
        assertThat(PdfOverlayService.rightAlignedX(at, 0)).isEqualTo(383f);
    }

    @Test
    void prepareText_atPosition_shrinksSoTheTextStaysInsideTheLeftPageMargin() throws IOException {
        String place = "Thanh pho Ho Chi Minh";
        try (PDDocument document = documentWithA4Page()) {
            var font = service.prepareText(document, place).font();
            float widthAtStart = font.getStringWidth(place) / 1000f * 10.5f;
            // token end leaving room for the text at about 8 pt only
            float end = 20 + widthAtStart * 8f / 10.5f + 0.1f;

            var prepared = service.prepareText(document, place,
                    new PlaceholderPosition(0, end - 40, 700, 40, 8));

            assertThat(prepared.size()).isEqualTo(8f);
            assertThat(end - font.getStringWidth(place) / 1000f * prepared.size()).isGreaterThanOrEqualTo(20f);
        }
    }

    @Test
    void prepareText_atPosition_nearTheRightEdge_keepsStartSizeBecauseTheTextGrowsLeft() throws IOException {
        try (PDDocument document = documentWithA4Page()) {
            var at = new PlaceholderPosition(0, 550, 700, 40, 8);

            assertThat(service.prepareText(document, "Thanh pho Ho Chi Minh", at).size()).isEqualTo(10.5f);
        }
    }

    @Test
    void prepareText_atPosition_tooWideAtMinimumSizeOrNoRoomLeftOfTheToken_isInvalidSignPlace()
            throws IOException {
        try (PDDocument document = documentWithA4Page()) {
            assertError(() -> service.prepareText(document, "W".repeat(30),
                    new PlaceholderPosition(0, 50, 700, 40, 8)), ErrorCode.INVALID_SIGN_PLACE);
            assertError(() -> service.prepareText(document, "I",
                    new PlaceholderPosition(0, 16, 700, 4, 8)), ErrorCode.INVALID_SIGN_PLACE);
        }
    }

    @Test
    void prepareText_atPosition_usesTheCropBoxLeftEdgeOfTheTokensPage() throws IOException {
        try (PDDocument document = documentWithA4Page()) {
            PDPage cropped = new PDPage(PDRectangle.A4);
            cropped.setCropBox(new PDRectangle(300, 0, 295, 800));
            document.addPage(cropped);

            assertThat(service.prepareText(document, "W".repeat(10),
                    new PlaceholderPosition(0, 320, 700, 20, 8)).size()).isEqualTo(10.5f);
            assertError(() -> service.prepareText(document, "W".repeat(10),
                    new PlaceholderPosition(1, 320, 700, 20, 8)), ErrorCode.INVALID_SIGN_PLACE);
        }
    }

    private static PDDocument documentWithA4Page() {
        PDDocument document = new PDDocument();
        document.addPage(new PDPage(PDRectangle.A4));
        return document;
    }

    @Test
    void drawText_hidesTheTokenAndWritesTheTextRightAlignedToIt() throws IOException {
        byte[] source = pdf("sign_place");
        PlaceholderPosition at = locator.findFirstToken(source, "sign_place").orElseThrow();
        byte[] result = draw(source, at, "I");
        // everything left of the one-letter text, over the full ascender/descender range of the token
        float left = at.x() - 1;
        float right = at.x() + at.width() - 8;
        assertThat(inkPixels(render(source, SCALE), SCALE, left, at.y() - 4, right, at.y() + 11)).isPositive();
        BufferedImage after = render(result, SCALE);
        assertThat(inkPixels(after, SCALE, left, at.y() - 4, right, at.y() + 11)).isZero();
        assertThat(inkPixels(after, SCALE, right, at.y(), at.x() + at.width(), at.y() + 8)).isPositive();
        TextPosition written = glyph(result, "I");
        assertThat(written.getXDirAdj() + written.getWidthDirAdj()).isCloseTo(at.x() + at.width(), within(0.5f));
        assertThat(PDRectangle.A4.getHeight() - written.getYDirAdj()).isCloseTo(at.y(), within(0.5f));
    }

    @Test
    void drawText_longPlace_growsLeftAndNeverPassesTheTokensRightEdge() throws IOException {
        byte[] source = pdfAt(330, "sign_place");
        PlaceholderPosition at = locator.findFirstToken(source, "sign_place").orElseThrow();
        // 30 characters (the BUG-037 limit), first and last glyph unique
        String place = "Q".concat("a".repeat(28)).concat("Z");

        byte[] result = draw(source, at, place);

        TextPosition last = glyph(result, "Z");
        assertThat(last.getXDirAdj() + last.getWidthDirAdj()).isCloseTo(at.x() + at.width(), within(0.5f));
        assertThat(glyph(result, "Q").getXDirAdj()).isBetween(20f, at.x());
    }

    private byte[] draw(byte[] source, PlaceholderPosition at, String text) throws IOException {
        try (PDDocument document = Loader.loadPDF(source); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            service.drawText(document, at, service.prepareText(document, text, at));
            document.save(out);
            return out.toByteArray();
        }
    }

    private static TextPosition glyph(byte[] pdf, String unicode) throws IOException {
        List<TextPosition> found = new ArrayList<>();
        try (PDDocument document = Loader.loadPDF(pdf)) {
            new PDFTextStripper() {
                @Override
                protected void processTextPosition(TextPosition position) {
                    if (unicode.equals(position.getUnicode())) {
                        found.add(position);
                    }
                }
            }.getText(document);
        }
        assertThat(found).hasSize(1);
        return found.get(0);
    }

    @Test
    void drawImage_fixedBoxCenteredOnTheTokenKeepingAspectRatio() throws IOException {
        // wide 2.6:1 image fills the 120x46 box; a square one is limited by the height
        assertImageBox(png(240, 92, Color.RED), 120, 46);
        assertImageBox(png(50, 50, Color.RED), 46, 46);
    }

    @Test
    void drawImage_notAnImage_isSigningFailed() throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf("cus_sign_place"))) {
            PlaceholderPosition at = new PlaceholderPosition(0, 100, 700, 70, 8);

            assertError(() -> service.drawImage(document, at, new byte[]{1, 2, 3}),
                    ErrorCode.CONTRACT_SIGNING_FAILED);
        }
    }

    private void assertImageBox(byte[] png, float width, float height) throws IOException {
        PlaceholderPosition at = new PlaceholderPosition(0, 200, 400, 70, 8);
        byte[] result;
        try (PDDocument document = Loader.loadPDF(pdf()); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            service.drawImage(document, at, png);
            document.save(out);
            result = out.toByteArray();
        }
        BufferedImage page = render(result, 1f);
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = -1, maxY = -1;
        for (int x = 0; x < page.getWidth(); x++) {
            for (int y = 0; y < page.getHeight(); y++) {
                if ((page.getRGB(x, y) & 0xFFFFFF) != 0xFFFFFF) {
                    minX = Math.min(minX, x);
                    minY = Math.min(minY, y);
                    maxX = Math.max(maxX, x);
                    maxY = Math.max(maxY, y);
                }
            }
        }
        assertThat((float) (maxX - minX + 1)).isCloseTo(width, within(2f));
        assertThat((float) (maxY - minY + 1)).isCloseTo(height, within(2f));
        assertThat((minX + maxX + 1) / 2f).isCloseTo(235f, within(2f));
        assertThat(page.getHeight() - (minY + maxY + 1) / 2f).isCloseTo(404f, within(2f));
    }

    private static void assertError(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(code);
    }
}
