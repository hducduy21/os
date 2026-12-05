package com.fis.OS.service;

import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.service.PdfPlaceholderLocator.PlaceholderPosition;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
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

import static com.fis.OS.service.OverlayPdfFixtures.*;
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
    void drawText_hidesTheTokenAndWritesTheTextAtItsPosition() throws IOException {
        byte[] source = pdf("sign_place");
        PlaceholderPosition at = locator.findFirstToken(source, "sign_place").orElseThrow();
        byte[] result;
        try (PDDocument document = Loader.loadPDF(source); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            service.drawText(document, at, service.prepareText(document, "I"));
            document.save(out);
            result = out.toByteArray();
        }
        // everything right of the one-letter text, over the full ascender/descender range of the token
        float left = at.x() + 8;
        float right = at.x() + at.width() + 1;
        assertThat(inkPixels(render(source, SCALE), SCALE, left, at.y() - 4, right, at.y() + 11)).isPositive();
        BufferedImage after = render(result, SCALE);
        assertThat(inkPixels(after, SCALE, left, at.y() - 4, right, at.y() + 11)).isZero();
        assertThat(inkPixels(after, SCALE, at.x(), at.y(), left, at.y() + 8)).isPositive();
        TextPosition written = glyph(result, "I");
        assertThat(written.getXDirAdj()).isCloseTo(at.x(), within(0.5f));
        assertThat(PDRectangle.A4.getHeight() - written.getYDirAdj()).isCloseTo(at.y(), within(0.5f));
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
